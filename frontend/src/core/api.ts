export interface Tokens {
  accessToken: string;
  refreshToken: string;
}

export interface LoginResponse extends Tokens {
  id: string;
  username: string;
}

export interface SignedKey {
  keyId: string;
  publicKey: string;
  signature: string;
}

export interface OwnDevice {
  id: string;
  name: string | null;
  identityKey: string;
  signingKey: string;
  oneTimeKeyCount: number;
  createdAt: string;
}

export interface ChatDevice {
  deviceId: string;
  userId: string;
  username: string;
  identityKey: string;
  signingKey: string;
}

export interface ClaimedKey extends SignedKey {
  deviceId: string;
  identityKey: string;
  signingKey: string;
  fallback: boolean;
}

export interface Envelope {
  id: string;
  messageId: string;
  sessionId: string;
  senderId: string;
  senderUsername: string;
  senderDeviceId: string;
  senderIdentityKey: string;
  type: number;
  ciphertext: string;
  createdAt: string;
}

export interface Post {
  id: string;
  authorUsername: string;
  content: string;
  createdAt: string;
}

export interface Page<T> {
  content: T[];
  page: number;
  last: boolean;
}

// status 0 = server unreachable
export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

const TIMEOUT_MS = 15_000;
const EXPIRY_MARGIN_MS = 30_000;

async function call<T>(method: string, path: string, body?: unknown, accessToken?: string): Promise<T> {
  let response: Response;
  try {
    response = await fetch(path, {
      method,
      headers: {
        ...(body !== undefined && { 'Content-Type': 'application/json' }),
        ...(accessToken && { Authorization: `Bearer ${accessToken}` }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(TIMEOUT_MS),
    });
  } catch {
    throw new ApiError(0, "Can't reach the server. Check that it is running.");
  }

  const text = await response.text().catch(() => '');
  let data: unknown;
  try {
    data = text ? JSON.parse(text) : undefined;
  } catch {
    data = undefined;
  }
  if (response.ok) {
    return data as T;
  }
  // Dev server: backend not running
  if (response.status >= 500 && data === undefined) {
    throw new ApiError(0, "Can't reach the server. Check that it is running.");
  }
  const message = (data as { error?: string } | undefined)?.error;
  throw new ApiError(response.status, message ?? `Request failed (${response.status})`);
}

export const register = (username: string, email: string, password: string) =>
  call<void>('POST', '/api/auth/register', { username, email, password });

export const login = (username: string, password: string, deviceId?: string) =>
  call<LoginResponse>('POST', '/api/auth/login', { username, password, deviceId });

function expiresAt(accessToken: string): number {
  try {
    const payload = accessToken.split('.')[1]!.replace(/-/g, '+').replace(/_/g, '/');
    return (JSON.parse(atob(payload)) as { exp: number }).exp * 1000;
  } catch {
    return 0;
  }
}

// Calls that need a login
export class Api {
  private refreshing?: Promise<string>;

  constructor(
    private tokens: Tokens,
    private readonly onTokens: (tokens: Tokens) => void,
    private readonly onExpired: () => void,
  ) {}

  get refreshToken(): string {
    return this.tokens.refreshToken;
  }

  async accessToken(forceRefresh = false): Promise<string> {
    if (!forceRefresh && expiresAt(this.tokens.accessToken) - EXPIRY_MARGIN_MS > Date.now()) {
      return this.tokens.accessToken;
    }
    this.refreshing ??= this.refresh().finally(() => (this.refreshing = undefined));
    return this.refreshing;
  }

  logout = () => call<void>('POST', '/api/auth/logout', { refreshToken: this.tokens.refreshToken });

  registerDevice = (device: {
    name: string;
    identityKey: string;
    signingKey: string;
    fallbackKey: SignedKey;
    oneTimeKeys: SignedKey[];
  }) => this.request<OwnDevice>('POST', '/api/devices', { ...device, refreshToken: this.tokens.refreshToken });

  devices = () => this.request<OwnDevice[]>('GET', '/api/devices');

  removeDevice = (id: string) => this.request<void>('DELETE', `/api/devices/${id}`);

  uploadKeys = (deviceId: string, keys: { oneTimeKeys: SignedKey[]; fallbackKey?: SignedKey }) =>
    this.request<OwnDevice>('POST', `/api/devices/${deviceId}/keys`, keys);

  pendingEnvelopes = (deviceId: string) => this.request<Envelope[]>('GET', `/api/devices/${deviceId}/envelopes`);

  acknowledge = (deviceId: string, envelopeIds: string[]) =>
    this.request<void>('POST', `/api/devices/${deviceId}/envelopes/ack`, { envelopeIds });

  createChat = () => this.request<{ sessionId: string }>('POST', '/api/chat/sessions');

  chats = () => this.request<{ sessionId: string }[]>('GET', '/api/chat/sessions');

  chatDevices = (chatId: string) => this.request<ChatDevice[]>('GET', `/api/chat/sessions/${chatId}/devices`);

  claimKeys = (chatId: string, deviceIds: string[]) =>
    this.request<ClaimedKey[]>('POST', `/api/chat/sessions/${chatId}/keys/claim`, { deviceIds });

  feed = (page: number) => this.request<Page<Post>>('GET', `/api/socialmedia/posts/feed?page=${page}&size=20`);

  createPost = (content: string) => this.request<Post>('POST', '/api/socialmedia/posts', { content });

  private async request<T>(method: string, path: string, body?: unknown): Promise<T> {
    try {
      return await call<T>(method, path, body, await this.accessToken());
    } catch (error) {
      // Token rejected early: renew once
      if (error instanceof ApiError && error.status === 401) {
        return call<T>(method, path, body, await this.accessToken(true));
      }
      throw error;
    }
  }

  private async refresh(): Promise<string> {
    try {
      const { accessToken, refreshToken } = await call<Tokens>('POST', '/api/auth/refresh', {
        refreshToken: this.tokens.refreshToken,
      });
      this.tokens = { accessToken, refreshToken };
      this.onTokens(this.tokens);
      return accessToken;
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        this.onExpired();
      }
      throw error;
    }
  }
}
