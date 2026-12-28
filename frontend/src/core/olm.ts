import { Account, Session } from '@dtelecom/vodozemac-wasm';
import { ed25519 } from '@noble/curves/ed25519.js';
import type { ClaimedKey, SignedKey } from './api';
import type { KnownDevice, StoredSession } from './db';

interface LiveSession extends StoredSession {
  session: Session;
}

type PublicKeys = Pick<KnownDevice, 'deviceId' | 'identityKey' | 'signingKey'>;

function decodeBase64(value: string): Uint8Array {
  return Uint8Array.from(atob(value), (char) => char.charCodeAt(0));
}

function hasValidSignature(signingKey: string, key: SignedKey): boolean {
  try {
    return ed25519.verify(
      decodeBase64(key.signature),
      new TextEncoder().encode(key.publicKey),
      decodeBase64(signingKey),
    );
  } catch {
    return false;
  }
}

const parseKeys = (json: string) =>
  Object.entries((JSON.parse(json) as { curve25519: Record<string, string> }).curve25519);

// Wrapper around vodozemac. Save the returned state before sending.
export class OlmDevice {
  private readonly sessions = new Map<string, LiveSession[]>();

  private constructor(private readonly account: Account) {}

  static create(): OlmDevice {
    return new OlmDevice(new Account());
  }

  static restore(accountPickle: string, sessions: StoredSession[]): OlmDevice {
    const device = new OlmDevice(Account.fromPickle(accountPickle));
    for (const stored of sessions) {
      device.addSession({ ...stored, session: Session.fromPickle(stored.pickle) });
    }
    return device;
  }

  pickle(): string {
    return this.account.pickle();
  }

  identity(): { identityKey: string; signingKey: string } {
    const keys = JSON.parse(this.account.identityKeys()) as { curve25519: string; ed25519: string };
    return { identityKey: keys.curve25519, signingKey: keys.ed25519 };
  }

  // Call markKeysAsPublished after uploading
  prepareKeys(count: number, withFallback: boolean): { oneTimeKeys: SignedKey[]; fallbackKey?: SignedKey } {
    const missing = count - parseKeys(this.account.oneTimeKeys()).length;
    if (missing > 0) {
      this.account.generateOneTimeKeys(missing);
    }
    if (withFallback && parseKeys(this.account.fallbackKey()).length === 0) {
      this.account.generateFallbackKey();
    }
    return {
      oneTimeKeys: this.sign(this.account.oneTimeKeys()),
      fallbackKey: this.sign(this.account.fallbackKey())[0],
    };
  }

  markKeysAsPublished(): void {
    this.account.markKeysAsPublished();
  }

  hasSession(deviceId: string): boolean {
    return this.sessions.has(deviceId);
  }

  startSession(device: PublicKeys, key: ClaimedKey): StoredSession {
    if (key.identityKey !== device.identityKey || !hasValidSignature(device.signingKey, key)) {
      throw new Error('The server sent a key that does not belong to this device');
    }
    const session = this.account.createOutboundSession(device.identityKey, key.publicKey);
    return this.remember(device.deviceId, session);
  }

  encrypt(deviceId: string, plaintext: string): { type: number; ciphertext: string; session: StoredSession } {
    const live = this.sessions.get(deviceId)?.reduce((a, b) => (b.lastUsed > a.lastUsed ? b : a));
    if (!live) {
      throw new Error('There is no encrypted session with this device');
    }
    const { type, body } = JSON.parse(live.session.encrypt(plaintext)) as { type: number; body: string };
    live.pickle = live.session.pickle();
    return { type, ciphertext: body, session: toStored(live) };
  }

  decrypt(
    device: PublicKeys,
    type: number,
    ciphertext: string,
  ): { plaintext: string; session: StoredSession; isNewSession: boolean } {
    for (const live of this.sessions.get(device.deviceId) ?? []) {
      try {
        const plaintext = live.session.decrypt(type, ciphertext);
        live.pickle = live.session.pickle();
        live.lastUsed = Date.now();
        return { plaintext, session: toStored(live), isNewSession: false };
      } catch {
        // Try the next session
      }
    }
    if (type !== 0) {
      throw new Error('No session can decrypt this message');
    }

    const inbound = this.account.createInboundSession(ciphertext);
    if (inbound.senderIdentityKey !== device.identityKey) {
      throw new Error('This message was not sent by the device it claims to be from');
    }
    const session = this.remember(device.deviceId, inbound.takeSession());
    return { plaintext: inbound.plaintext, session, isNewSession: true };
  }

  private sign(keysJson: string): SignedKey[] {
    return parseKeys(keysJson).map(([keyId, publicKey]) => ({
      keyId,
      publicKey,
      signature: this.account.sign(publicKey),
    }));
  }

  private remember(deviceId: string, session: Session): StoredSession {
    const live: LiveSession = {
      key: `${deviceId}|${session.sessionId()}`,
      deviceId,
      pickle: session.pickle(),
      lastUsed: Date.now(),
      session,
    };
    this.addSession(live);
    return toStored(live);
  }

  private addSession(live: LiveSession): void {
    this.sessions.set(live.deviceId, [...(this.sessions.get(live.deviceId) ?? []), live]);
  }
}

function toStored({ key, deviceId, pickle, lastUsed }: LiveSession): StoredSession {
  return { key, deviceId, pickle, lastUsed };
}
