import { ApiError, type Envelope } from './api';

export type ServerFrame =
  | { type: 'MESSAGE'; envelope: Envelope }
  | { type: 'SENT'; messageId: string; createdAt: string }
  | {
      type: 'ERROR';
      message: string;
      messageId: string | null;
      missingDevices: string[] | null;
      unknownDevices: string[] | null;
    };

export type ConnectionState = 'connecting' | 'open' | 'refused';

const MAX_RETRY_DELAY_MS = 30_000;
const POLICY_VIOLATION = 1008;

// One chat's WebSocket, with reconnect
export class ChatConnection {
  private socket?: WebSocket;
  private failures = 0;
  private closed = false;
  private retryTimer?: ReturnType<typeof setTimeout>;

  constructor(
    private readonly chatId: string,
    private readonly deviceId: string,
    private readonly accessToken: (forceRefresh: boolean) => Promise<string>,
    private readonly listener: {
      onOpen: () => void;
      onFrame: (frame: ServerFrame) => void;
      onState: (state: ConnectionState) => void;
    },
  ) {
    window.addEventListener('online', this.retryNow);
    void this.connect();
  }

  // Returns false when offline
  send(message: unknown): boolean {
    if (this.socket?.readyState !== WebSocket.OPEN) {
      return false;
    }
    this.socket.send(JSON.stringify(message));
    return true;
  }

  close(): void {
    this.closed = true;
    clearTimeout(this.retryTimer);
    window.removeEventListener('online', this.retryNow);
    this.socket?.close();
  }

  private retryNow = () => {
    if (this.retryTimer !== undefined) {
      clearTimeout(this.retryTimer);
      void this.connect();
    }
  };

  private async connect(): Promise<void> {
    this.retryTimer = undefined;
    this.listener.onState('connecting');

    let token: string;
    try {
      // Renews the token after a failure
      token = await this.accessToken(this.failures > 0);
    } catch (error) {
      if (!(error instanceof ApiError && error.status === 401)) {
        this.scheduleRetry();
      }
      return;
    }
    if (this.closed) {
      return;
    }

    const url = new URL(`/ws/chat/${this.chatId}`, window.location.href);
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
    url.searchParams.set('deviceId', this.deviceId);
    url.searchParams.set('access_token', token);

    const socket = new WebSocket(url);
    this.socket = socket;
    socket.onopen = () => {
      this.failures = 0;
      this.listener.onState('open');
      this.listener.onOpen();
    };
    socket.onmessage = (event) => this.listener.onFrame(JSON.parse(event.data as string) as ServerFrame);
    socket.onclose = (event) => {
      if (this.closed) {
        return;
      }
      if (event.code === POLICY_VIOLATION) {
        this.close();
        this.listener.onState('refused');
        return;
      }
      this.scheduleRetry();
    };
  }

  private scheduleRetry(): void {
    if (this.closed) {
      return;
    }
    this.listener.onState('connecting');
    const delay = Math.min(1000 * 2 ** this.failures, MAX_RETRY_DELAY_MS);
    this.failures++;
    this.retryTimer = setTimeout(() => void this.connect(), delay * (0.75 + Math.random() / 2));
  }
}
