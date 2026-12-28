import type { KnownDevice } from './db';

// Made from the keys of all devices in the chat
export async function safetyNumber(devices: KnownDevice[]): Promise<string> {
  const userIds = [...new Set(devices.map((device) => device.userId))].sort();
  const parts = await Promise.all(
    userIds.map(async (userId) => {
      const keys = devices
        .filter((device) => device.userId === userId)
        .map((device) => `${device.identityKey}|${device.signingKey}`)
        .sort();
      const data = new TextEncoder().encode(['dteema-safety-number-1', userId, ...keys].join('\n'));
      return toDigits(new Uint8Array(await crypto.subtle.digest('SHA-512', data)));
    }),
  );
  return parts.join(' ');
}

// Six groups of five digits
function toDigits(hash: Uint8Array): string {
  return Array.from({ length: 6 }, (_, group) => {
    const value = hash.slice(group * 5, group * 5 + 5).reduce((sum, byte) => sum * 256 + byte, 0);
    return String(value % 100_000).padStart(5, '0');
  }).join(' ');
}
