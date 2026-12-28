import { type Api, ApiError, type Envelope } from './api';
import { ChatConnection, type ConnectionState, type ServerFrame } from './connection';
import { type Chat, type Database, type KnownDevice, type Message, type OutgoingEnvelope, save, type StoredSession } from './db';
import type { OlmDevice } from './olm';

export interface User {
  id: string;
  username: string;
}

export interface MessengerState {
  chats: Chat[];
  messages: Message[];
  connections: Record<string, ConnectionState>;
}

export const MAX_MESSAGE_LENGTH = 4000;
// Server limit: 16384 base64 characters
const MAX_PLAINTEXT_BYTES = 11_500;
const MAX_ONE_TIME_KEYS = 50;
const MIN_ONE_TIME_KEYS = 20;
const MAX_DEVICE_LIST_RETRIES = 3;
const CHECK_INTERVAL_MS = 8_000;
const JOIN_ATTEMPTS = 25;
const JOIN_INTERVAL_MS = 200;

// The encrypted content
interface Plaintext {
  v: 1;
  chatId: string;
  messageId: string;
  text: string;
}

const messageKey = (senderDeviceId: string, messageId: string) => `${senderDeviceId}:${messageId}`;
const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

export class Messenger {
  private readonly chats = new Map<string, Chat>();
  private readonly messages = new Map<string, Message>();
  private readonly devices = new Map<string, KnownDevice>();
  private readonly chatDevices = new Map<string, KnownDevice[]>();
  private readonly connections = new Map<string, ChatConnection>();
  private readonly connectionStates: Record<string, ConnectionState> = {};
  private readonly joinErrors = new Map<string, string>();
  private readonly deviceListRetries = new Map<string, number>();
  private queue: Promise<unknown> = Promise.resolve();
  private checkTimer?: ReturnType<typeof setTimeout>;
  private stopped = false;

  constructor(
    private readonly db: Database,
    private readonly api: Api,
    private readonly olm: OlmDevice,
    private readonly user: User,
    private readonly deviceId: string,
    private readonly listener: { onChange: (state: MessengerState) => void; onDeviceRemoved: () => void },
  ) {}

  async start(): Promise<void> {
    const [chats, messages, devices] = await Promise.all([
      this.db.getAll('chats'),
      this.db.getAll('messages'),
      this.db.getAll('devices'),
    ]);
    chats.forEach((chat) => this.chats.set(chat.id, chat));
    messages.forEach((message) => this.messages.set(message.key, message));
    devices.forEach((device) => this.devices.set(device.deviceId, device));
    this.changed();

    chats.forEach((chat) => this.connect(chat.id));
    void this.inBackground(() => this.replenishKeys());
    void this.checkRegularly();
  }

  stop(): void {
    this.stopped = true;
    clearTimeout(this.checkTimer);
    this.connections.forEach((connection) => connection.close());
  }

  async createChat(): Promise<string> {
    const { sessionId } = await this.api.createChat();
    await this.addChat(sessionId);
    return sessionId;
  }

  // Connecting joins the chat
  async joinChat(chatId: string): Promise<void> {
    if (this.chats.has(chatId)) {
      return;
    }
    this.joinErrors.delete(chatId);
    this.connect(chatId);
    try {
      for (let attempt = 0; attempt < JOIN_ATTEMPTS; attempt++) {
        await sleep(JOIN_INTERVAL_MS);
        const refused = this.joinErrors.get(chatId);
        if (refused) {
          throw new Error(refused);
        }
        if (this.connectionStates[chatId] === 'open' && (await this.isParticipant(chatId))) {
          await this.addChat(chatId);
          await this.refreshChat(chatId);
          return;
        }
      }
      throw new Error("Couldn't join the chat. Try again.");
    } catch (error) {
      this.disconnect(chatId);
      throw error;
    }
  }

  refreshChat(chatId: string): Promise<void> {
    return this.enqueue(async () => void (await this.loadChatDevices(chatId)));
  }

  devicesOf(chatId: string): KnownDevice[] {
    return this.chatDevices.get(chatId) ?? [];
  }

  async send(chatId: string, text: string): Promise<void> {
    const messageId = crypto.randomUUID();
    if (new TextEncoder().encode(this.plaintext(chatId, messageId, text)).length > MAX_PLAINTEXT_BYTES) {
      throw new Error('This message is too long. Split it into shorter ones.');
    }
    const message: Message = {
      key: messageKey(this.deviceId, messageId),
      messageId,
      chatId,
      kind: 'text',
      senderId: this.user.id,
      text,
      createdAt: Date.now(),
      status: 'sending',
    };
    await this.store({ messages: [message] });
    void this.inBackground(() => this.transmit(message.key));
  }

  async retry(key: string): Promise<void> {
    const message = this.messages.get(key);
    if (message?.status === 'failed') {
      this.deviceListRetries.delete(message.messageId);
      await this.store({ messages: [{ ...message, status: 'sending', error: undefined, envelopes: undefined }] });
      void this.inBackground(() => this.transmit(key));
    }
  }

  async markRead(chatId: string): Promise<void> {
    const chat = this.chats.get(chatId);
    const latest = Math.max(0, ...this.messagesOf(chatId).map((message) => message.createdAt));
    if (chat && latest > chat.lastReadAt) {
      await this.store({ chat: { ...chat, lastReadAt: latest } });
    }
  }

  async setVerified(chatId: string, safetyNumber: string | undefined): Promise<void> {
    const chat = this.chats.get(chatId);
    if (chat) {
      await this.store({ chat: { ...chat, verifiedNumber: safetyNumber } });
    }
  }

  // Sending

  private async transmit(key: string): Promise<void> {
    let message = this.messages.get(key);
    if (!message || message.status !== 'sending') {
      return;
    }
    if (!message.envelopes) {
      try {
        message = await this.encryptMessage(message);
      } catch (error) {
        if (error instanceof ApiError && error.status === 0) {
          return; // Offline: sent later
        }
        await this.store({ messages: [{ ...message, status: 'failed', error: errorText(error) }] });
        return;
      }
    }
    this.connections.get(message.chatId)?.send({ messageId: message.messageId, envelopes: message.envelopes });
  }

  private async encryptMessage(message: Message): Promise<Message> {
    const { chatId, messageId, text } = message;
    const devices = this.chatDevices.get(chatId) ?? (await this.loadChatDevices(chatId));
    const recipients = devices.filter((device) => device.deviceId !== this.deviceId);
    if (!recipients.some((device) => device.userId !== this.user.id)) {
      throw new Error('The other person has no device in this chat.');
    }

    const sessions = new Map<string, StoredSession>();
    const withoutSession = recipients.filter((device) => !this.olm.hasSession(device.deviceId));
    if (withoutSession.length > 0) {
      const keys = await this.api.claimKeys(chatId, withoutSession.map((device) => device.deviceId));
      for (const device of withoutSession) {
        const key = keys.find((candidate) => candidate.deviceId === device.deviceId);
        if (!key) {
          throw new Error('The server did not return a key for every device.');
        }
        const session = this.olm.startSession(device, key);
        sessions.set(session.key, session);
      }
    }

    const plaintext = this.plaintext(chatId, messageId, text);
    const envelopes: OutgoingEnvelope[] = recipients.map((device) => {
      const { type, ciphertext, session } = this.olm.encrypt(device.deviceId, plaintext);
      sessions.set(session.key, session);
      return { deviceId: device.deviceId, type, ciphertext };
    });

    // Must be saved before sending
    const encrypted: Message = { ...message, envelopes };
    await this.store({ messages: [encrypted], sessions: [...sessions.values()] });
    return encrypted;
  }

  private plaintext(chatId: string, messageId: string, text: string): string {
    return JSON.stringify({ v: 1, chatId, messageId, text } satisfies Plaintext);
  }

  private async handleSent(messageId: string, createdAt: string): Promise<void> {
    const message = this.messages.get(messageKey(this.deviceId, messageId));
    if (message && message.status !== 'sent') {
      const { envelopes: _envelopes, error: _error, ...rest } = message;
      await this.store({ messages: [{ ...rest, status: 'sent', createdAt: Date.parse(createdAt) }] });
    }
    this.deviceListRetries.delete(messageId);
  }

  private async handleRejected(chatId: string, frame: ServerFrame & { type: 'ERROR' }): Promise<void> {
    const message = this.messages.get(messageKey(this.deviceId, frame.messageId!));
    if (!message || message.status !== 'sending') {
      return;
    }
    const retries = this.deviceListRetries.get(message.messageId) ?? 0;
    if ((frame.missingDevices || frame.unknownDevices) && retries < MAX_DEVICE_LIST_RETRIES) {
      // Devices changed: encrypt again
      this.deviceListRetries.set(message.messageId, retries + 1);
      this.chatDevices.delete(chatId);
      await this.store({ messages: [{ ...message, envelopes: undefined }] });
      await this.transmit(message.key);
      return;
    }
    await this.store({ messages: [{ ...message, status: 'failed', error: frame.message }] });
  }

  // Receiving

  private async checkRegularly(): Promise<void> {
    await this.inBackground(() => this.syncChats());
    await this.inBackground(() => this.fetchPending());
    if (!this.stopped) {
      this.checkTimer = setTimeout(() => void this.checkRegularly(), CHECK_INTERVAL_MS);
    }
  }

  private async syncChats(): Promise<void> {
    for (const { sessionId } of await this.api.chats()) {
      await this.addChat(sessionId);
    }
  }

  private async fetchPending(): Promise<void> {
    for (;;) {
      const envelopes = await this.api.pendingEnvelopes(this.deviceId);
      if (envelopes.length === 0) {
        return;
      }
      await this.receive(envelopes);
    }
  }

  private async receive(envelopes: Envelope[]): Promise<void> {
    let usedOneTimeKey = false;
    for (const envelope of envelopes) {
      usedOneTimeKey = (await this.receiveOne(envelope)) || usedOneTimeKey;
    }
    // The server deletes its copy
    await this.api.acknowledge(this.deviceId, envelopes.map((envelope) => envelope.id));
    if (usedOneTimeKey) {
      await this.replenishKeys();
    }
  }

  // Returns true if a one-time key was used
  private async receiveOne(envelope: Envelope): Promise<boolean> {
    const key = messageKey(envelope.senderDeviceId, envelope.messageId);
    if (this.messages.has(key)) {
      return false;
    }
    await this.addChat(envelope.sessionId);

    const message: Message = {
      key,
      messageId: envelope.messageId,
      chatId: envelope.sessionId,
      kind: 'text',
      senderId: envelope.senderId,
      text: '',
      createdAt: Date.parse(envelope.createdAt),
      status: 'received',
    };

    const sender = await this.senderOf(envelope);
    let decrypted: ReturnType<OlmDevice['decrypt']>;
    try {
      if (!sender) {
        throw new Error('The sender does not match the known device');
      }
      decrypted = this.olm.decrypt(sender, envelope.type, envelope.ciphertext);
    } catch (error) {
      console.warn('Could not decrypt a message:', error);
      await this.store({ messages: [{ ...message, kind: 'unreadable' }] });
      return false;
    }

    const content = parsePlaintext(decrypted.plaintext);
    const isGenuine = content?.chatId === envelope.sessionId && content.messageId === envelope.messageId;
    await this.store({
      account: decrypted.isNewSession ? this.olm.pickle() : undefined,
      sessions: [decrypted.session],
      messages: [isGenuine ? { ...message, text: content.text } : { ...message, kind: 'unreadable' }],
    });
    return decrypted.isNewSession;
  }

  private async senderOf(envelope: Envelope): Promise<KnownDevice | undefined> {
    if (!this.devices.has(envelope.senderDeviceId)) {
      try {
        await this.loadChatDevices(envelope.sessionId);
      } catch (error) {
        if (error instanceof ApiError) {
          throw error;
        }
        return undefined; // Device list not trusted
      }
    }
    const known = this.devices.get(envelope.senderDeviceId);
    if (known) {
      const matches = known.userId === envelope.senderId && known.identityKey === envelope.senderIdentityKey;
      return matches ? known : undefined;
    }
    // Device was removed
    return {
      deviceId: envelope.senderDeviceId,
      userId: envelope.senderId,
      username: envelope.senderUsername,
      identityKey: envelope.senderIdentityKey,
      signingKey: '',
    };
  }

  // Chats and devices

  private async loadChatDevices(chatId: string): Promise<KnownDevice[]> {
    const listed: KnownDevice[] = await this.api.chatDevices(chatId);
    const chat = this.chats.get(chatId);
    if (!chat) {
      return listed;
    }

    const newDevices: KnownDevice[] = [];
    for (const device of listed) {
      const known = this.devices.get(device.deviceId);
      if (!known) {
        newDevices.push(device);
      } else if (
        known.userId !== device.userId ||
        known.identityKey !== device.identityKey ||
        known.signingKey !== device.signingKey
      ) {
        throw new Error('The keys of a known device changed. Someone may be trying to read this chat.');
      }
    }
    const others = new Map(
      listed.filter((device) => device.userId !== this.user.id).map((device) => [device.userId, device.username]),
    );
    const [peerId, peerName] = [...others][0] ?? [chat.peerId, chat.peerName];
    if (others.size > 1 || (chat.peerId && peerId !== chat.peerId)) {
      throw new Error('There is an unexpected person in this chat. Nothing was sent.');
    }

    const added = listed.filter((device) => !chat.deviceIds.includes(device.deviceId));
    const isFirstLook = (userId: string) =>
      !chat.deviceIds.some((deviceId) => this.devices.get(deviceId)?.userId === userId);
    const notices = added
      .filter((device) => device.deviceId !== this.deviceId && !isFirstLook(device.userId))
      .map((device) => this.newDeviceNotice(chatId, device));

    if (newDevices.length > 0 || added.length > 0 || peerId !== chat.peerId) {
      await this.store({
        devices: newDevices,
        chat: { ...chat, peerId, peerName, deviceIds: [...chat.deviceIds, ...added.map((device) => device.deviceId)] },
        messages: notices,
      });
    }
    this.chatDevices.set(chatId, listed);
    this.changed();
    return listed;
  }

  private newDeviceNotice(chatId: string, device: KnownDevice): Message {
    const who = device.userId === this.user.id ? 'You' : device.username;
    return {
      key: `notice:${chatId}:${device.deviceId}`,
      messageId: device.deviceId,
      chatId,
      kind: 'notice',
      senderId: device.userId,
      text: `${who} added a new device. The safety number has changed.`,
      createdAt: Date.now(),
      status: 'received',
    };
  }

  private async addChat(chatId: string): Promise<void> {
    if (this.chats.has(chatId)) {
      return;
    }
    await this.store({ chat: newChat(chatId) });
    this.connect(chatId);
  }

  private async isParticipant(chatId: string): Promise<boolean> {
    try {
      await this.api.chatDevices(chatId);
      return true;
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        return false;
      }
      throw error;
    }
  }

  private connect(chatId: string): void {
    if (this.stopped || this.connections.has(chatId)) {
      return;
    }
    this.connections.set(
      chatId,
      new ChatConnection(chatId, this.deviceId, (force) => this.api.accessToken(force), {
        onOpen: () => {
          void this.inBackground(() => this.fetchPending());
          void this.inBackground(async () => {
            if (this.chats.has(chatId)) {
              await this.loadChatDevices(chatId);
            }
          });
          void this.inBackground(() => this.transmitWaiting(chatId));
        },
        onFrame: (frame) => this.handleFrame(chatId, frame),
        onState: (state) => {
          this.connectionStates[chatId] = state;
          this.changed();
        },
      }),
    );
  }

  private disconnect(chatId: string): void {
    this.connections.get(chatId)?.close();
    this.connections.delete(chatId);
    delete this.connectionStates[chatId];
    this.changed();
  }

  private handleFrame(chatId: string, frame: ServerFrame): void {
    if (frame.type === 'MESSAGE') {
      void this.inBackground(() => this.receive([frame.envelope]));
    } else if (frame.type === 'SENT') {
      void this.inBackground(() => this.handleSent(frame.messageId, frame.createdAt));
    } else if (frame.messageId) {
      void this.inBackground(() => this.handleRejected(chatId, frame));
    } else {
      this.joinErrors.set(chatId, frame.message);
    }
  }

  private async transmitWaiting(chatId: string): Promise<void> {
    for (const message of this.messagesOf(chatId)) {
      if (message.status === 'sending') {
        await this.transmit(message.key);
      }
    }
  }

  private async replenishKeys(): Promise<void> {
    const device = (await this.api.devices()).find((candidate) => candidate.id === this.deviceId);
    if (!device) {
      this.listener.onDeviceRemoved();
      return;
    }
    if (device.oneTimeKeyCount >= MIN_ONE_TIME_KEYS) {
      return;
    }
    // No keys left: replace the fallback key too
    const keys = this.olm.prepareKeys(MAX_ONE_TIME_KEYS - device.oneTimeKeyCount, device.oneTimeKeyCount === 0);
    await this.store({ account: this.olm.pickle() });
    await this.api.uploadKeys(this.deviceId, keys);
    this.olm.markKeysAsPublished();
    await this.store({ account: this.olm.pickle() });
  }

  // Shared

  private messagesOf(chatId: string): Message[] {
    return [...this.messages.values()]
      .filter((message) => message.chatId === chatId)
      .sort((a, b) => a.createdAt - b.createdAt);
  }

  private async store(changes: Parameters<typeof save>[1]): Promise<void> {
    await save(this.db, changes);
    changes.devices?.forEach((device) => this.devices.set(device.deviceId, device));
    changes.messages?.forEach((message) => this.messages.set(message.key, message));
    if (changes.chat) {
      this.chats.set(changes.chat.id, changes.chat);
    }
    this.changed();
  }

  private changed(): void {
    if (this.stopped) {
      return;
    }
    this.listener.onChange({
      chats: [...this.chats.values()],
      messages: [...this.messages.values()].sort((a, b) => a.createdAt - b.createdAt),
      connections: { ...this.connectionStates },
    });
  }

  // One task at a time
  private enqueue<T>(task: () => Promise<T>): Promise<T> {
    const result = this.queue.then(() => {
      if (this.stopped) {
        throw new Error('Signed out');
      }
      return task();
    });
    this.queue = result.catch(() => undefined);
    return result;
  }

  private inBackground(task: () => Promise<void>): Promise<void> {
    return this.enqueue(task).catch((error: unknown) => {
      // Offline is expected
      if (!this.stopped && !(error instanceof ApiError && error.status === 0)) {
        console.warn('Background task failed:', error);
      }
    });
  }
}

function newChat(id: string): Chat {
  return { id, deviceIds: [], createdAt: Date.now(), lastReadAt: 0 };
}

function parsePlaintext(json: string): Plaintext | undefined {
  try {
    const content = JSON.parse(json) as Partial<Plaintext>;
    return content.v === 1 && typeof content.text === 'string' ? (content as Plaintext) : undefined;
  } catch {
    return undefined;
  }
}

function errorText(error: unknown): string {
  return error instanceof Error ? error.message : 'Something went wrong.';
}
