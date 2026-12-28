import { deleteDB, openDB, type DBSchema, type IDBPDatabase } from 'idb';

export interface KnownDevice {
  deviceId: string;
  userId: string;
  username: string;
  identityKey: string;
  signingKey: string;
}

export interface StoredSession {
  key: string;
  deviceId: string;
  pickle: string;
  lastUsed: number;
}

export interface Chat {
  id: string;
  peerId?: string;
  peerName?: string;
  // Devices seen so far
  deviceIds: string[];
  createdAt: number;
  lastReadAt: number;
  verifiedNumber?: string;
}

export interface OutgoingEnvelope {
  deviceId: string;
  type: number;
  ciphertext: string;
}

export interface Message {
  key: string;
  messageId: string;
  chatId: string;
  kind: 'text' | 'notice' | 'unreadable';
  senderId: string;
  text: string;
  createdAt: number;
  status: 'sending' | 'sent' | 'failed' | 'received';
  error?: string;
  // Kept until sent
  envelopes?: OutgoingEnvelope[];
}

interface Schema extends DBSchema {
  settings: { key: 'account' | 'deviceId'; value: string };
  sessions: { key: string; value: StoredSession };
  devices: { key: string; value: KnownDevice };
  chats: { key: string; value: Chat };
  messages: { key: string; value: Message };
}

export type Database = IDBPDatabase<Schema>;

const name = (userId: string) => `dteema-${userId}`;

export function openDatabase(userId: string): Promise<Database> {
  return openDB<Schema>(name(userId), 1, {
    upgrade(db) {
      db.createObjectStore('settings');
      db.createObjectStore('sessions', { keyPath: 'key' });
      db.createObjectStore('devices', { keyPath: 'deviceId' });
      db.createObjectStore('chats', { keyPath: 'id' });
      db.createObjectStore('messages', { keyPath: 'key' });
    },
  });
}

export const deleteDatabase = (userId: string) => deleteDB(name(userId));

// Keeps the messages
export async function forgetDevice(db: Database): Promise<void> {
  const tx = db.transaction(['settings', 'sessions'], 'readwrite');
  await Promise.all([tx.objectStore('settings').clear(), tx.objectStore('sessions').clear(), tx.done]);
}

export interface Changes {
  account?: string;
  sessions?: StoredSession[];
  devices?: KnownDevice[];
  chat?: Chat;
  messages?: Message[];
}

// All or nothing
export async function save(db: Database, changes: Changes): Promise<void> {
  const tx = db.transaction(['settings', 'sessions', 'devices', 'chats', 'messages'], 'readwrite');
  const writes: Promise<unknown>[] = [];
  if (changes.account !== undefined) {
    writes.push(tx.objectStore('settings').put(changes.account, 'account'));
  }
  changes.sessions?.forEach((session) => writes.push(tx.objectStore('sessions').put(session)));
  changes.devices?.forEach((device) => writes.push(tx.objectStore('devices').put(device)));
  if (changes.chat) {
    writes.push(tx.objectStore('chats').put(changes.chat));
  }
  changes.messages?.forEach((message) => writes.push(tx.objectStore('messages').put(message)));
  await Promise.all([...writes, tx.done]);
}
