import init from '@dtelecom/vodozemac-wasm';
import { Api, ApiError, login, type OwnDevice, register, type Tokens } from './api';
import { type Database, deleteDatabase, forgetDevice, openDatabase } from './db';
import { Messenger, type MessengerState, type User } from './messenger';
import { OlmDevice } from './olm';

export type AppState =
  | { phase: 'loading' }
  | { phase: 'signedOut'; notice?: string }
  | { phase: 'otherTab' }
  | { phase: 'failed'; error: string }
  | { phase: 'tooManyDevices'; devices: OwnDevice[] }
  | ({ phase: 'ready'; user: User; deviceId: string; messenger: Messenger; api: Api } & MessengerState);

interface SavedLogin extends Tokens {
  user: User;
}

const LOGIN_KEY = 'dteema.login';
const USERS_KEY = 'dteema.users';
const ONE_TIME_KEYS = 50;

function readJson<T>(key: string): T | undefined {
  try {
    return JSON.parse(localStorage.getItem(key) ?? 'null') ?? undefined;
  } catch {
    return undefined;
  }
}

// Login, device registration and current screen
class App {
  private state: AppState = { phase: 'loading' };
  private readonly listeners = new Set<() => void>();
  private current?: { user: User; api: Api; db: Database; messenger?: Messenger };
  private releaseTab?: () => void;

  subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };

  getState = () => this.state;

  async start(): Promise<void> {
    const saved = readJson<SavedLogin>(LOGIN_KEY);
    if (saved) {
      await this.open(saved);
    } else {
      this.setState({ phase: 'signedOut' });
    }
  }

  async signIn(usernameInput: string, password: string): Promise<void> {
    // Same as the server
    const username = usernameInput.trim().toLowerCase();
    const response = await this.loginOnThisDevice(username, password);

    const user = { id: response.id, username: response.username };
    localStorage.setItem(USERS_KEY, JSON.stringify({ ...readJson<object>(USERS_KEY), [username]: user.id }));
    const saved: SavedLogin = { user, accessToken: response.accessToken, refreshToken: response.refreshToken };
    localStorage.setItem(LOGIN_KEY, JSON.stringify(saved));
    await this.open(saved);
  }

  async signUp(username: string, email: string, password: string): Promise<void> {
    await register(username, email, password);
    await this.signIn(username, password);
  }

  // Keeps keys and messages
  async signOut(): Promise<void> {
    await this.current?.api.logout().catch(() => undefined);
    this.close();
    this.setState({ phase: 'signedOut' });
  }

  async removeDevice(id: string): Promise<void> {
    const current = this.current;
    if (!current) {
      return;
    }
    const isThisDevice = (await current.db.get('settings', 'deviceId')) === id;
    await current.api.removeDevice(id);
    if (isThisDevice) {
      this.close();
      await deleteDatabase(current.user.id);
      this.setState({ phase: 'signedOut', notice: 'This device was removed and its messages were deleted.' });
    } else if (this.state.phase === 'tooManyDevices') {
      await this.finishOpening();
    }
  }

  private async loginOnThisDevice(username: string, password: string) {
    const userId = readJson<Record<string, string>>(USERS_KEY)?.[username];
    if (!userId) {
      return login(username, password);
    }
    const db = await openDatabase(userId);
    try {
      const deviceId = await db.get('settings', 'deviceId');
      try {
        return await login(username, password, deviceId);
      } catch (error) {
        if (!deviceId || !(error instanceof ApiError && error.status === 404)) {
          throw error;
        }
        // Device was removed
        await forgetDevice(db);
        return await login(username, password);
      }
    } finally {
      db.close();
    }
  }

  private async open(saved: SavedLogin): Promise<void> {
    this.setState({ phase: 'loading' });
    // One tab per user
    if (!(await this.claimTab(saved.user.id))) {
      this.setState({ phase: 'otherTab' });
      return;
    }
    try {
      this.current?.db.close();
      await init();
      const api = new Api(
        saved,
        (tokens) => localStorage.setItem(LOGIN_KEY, JSON.stringify({ ...saved, ...tokens })),
        () => this.signedOutBy('Your login on this device has ended. Log in again to continue.'),
      );
      this.current = { user: saved.user, api, db: await openDatabase(saved.user.id) };
      void navigator.storage?.persist?.();
      await this.finishOpening();
    } catch (error) {
      this.fail(error);
    }
  }

  private async finishOpening(): Promise<void> {
    const { user, api, db } = this.current!;
    const pickle = await db.get('settings', 'account');
    const olm = pickle ? OlmDevice.restore(pickle, await db.getAll('sessions')) : OlmDevice.create();

    let deviceId = await db.get('settings', 'deviceId');
    if (!deviceId) {
      try {
        deviceId = await this.registerDevice(olm);
      } catch (error) {
        if (error instanceof ApiError && error.status === 409) {
          this.setState({ phase: 'tooManyDevices', devices: await api.devices() });
          return;
        }
        throw error;
      }
    }

    const messenger = new Messenger(db, api, olm, user, deviceId, {
      onChange: (state) => this.setState({ phase: 'ready', user, deviceId, messenger, api, ...state }),
      onDeviceRemoved: () => this.signedOutBy('This device was removed from your account. Log in to add it again.'),
    });
    this.current!.messenger = messenger;
    await messenger.start();
  }

  private async registerDevice(olm: OlmDevice): Promise<string> {
    const { api, db } = this.current!;
    const { oneTimeKeys, fallbackKey } = olm.prepareKeys(ONE_TIME_KEYS, true);
    await db.put('settings', olm.pickle(), 'account');
    const device = await api.registerDevice({
      name: describeBrowser(),
      ...olm.identity(),
      oneTimeKeys,
      fallbackKey: fallbackKey!,
    });
    olm.markKeysAsPublished();
    await db.put('settings', olm.pickle(), 'account');
    await db.put('settings', device.id, 'deviceId');
    return device.id;
  }

  private claimTab(userId: string): Promise<boolean> {
    if (this.releaseTab) {
      return Promise.resolve(true); // Already held
    }
    return new Promise((resolve) => {
      void navigator.locks.request(`dteema-${userId}`, { ifAvailable: true }, (lock) => {
        resolve(lock !== null);
        return lock && new Promise<void>((release) => (this.releaseTab = release));
      });
    });
  }

  private signedOutBy(notice: string): void {
    this.close();
    this.setState({ phase: 'signedOut', notice });
  }

  private close(): void {
    this.current?.messenger?.stop();
    this.current?.db.close();
    this.current = undefined;
    localStorage.removeItem(LOGIN_KEY);
    this.releaseTab?.();
    this.releaseTab = undefined;
  }

  private fail(error: unknown): void {
    if (this.state.phase !== 'signedOut') {
      this.setState({ phase: 'failed', error: error instanceof Error ? error.message : 'Something went wrong.' });
    }
  }

  private setState(state: AppState): void {
    this.state = state;
    this.listeners.forEach((listener) => listener());
  }
}

function describeBrowser(): string {
  const agent = navigator.userAgent;
  const browser = ['Firefox', 'Edg', 'OPR', 'Chrome', 'Safari'].find((name) => agent.includes(name));
  const system = ['Android', 'iPhone', 'iPad', 'Windows', 'Mac', 'Linux'].find((name) => agent.includes(name));
  const names: Record<string, string> = { Edg: 'Edge', OPR: 'Opera' };
  return `${browser ? (names[browser] ?? browser) : 'Browser'} on ${system ?? 'unknown system'}`;
}

export const app = new App();
