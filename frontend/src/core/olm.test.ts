import { expect, test } from 'vitest';
import type { ClaimedKey } from './api';
import { OlmDevice } from './olm';
import { safetyNumber } from './safetyNumber';

function newDevice(deviceId: string) {
  const olm = OlmDevice.create();
  const keys = olm.prepareKeys(3, true);
  olm.markKeysAsPublished();
  const info = { deviceId, userId: `user-of-${deviceId}`, username: deviceId, ...olm.identity() };
  const claim = (index = 0): ClaimedKey => ({ ...info, ...keys.oneTimeKeys[index]!, fallback: false });
  return { olm, info, keys, claim };
}

test('two devices can talk, also after being restored from storage', () => {
  const alice = newDevice('a');
  const bob = newDevice('b');
  const aliceSession = alice.olm.startSession(bob.info, bob.claim());

  const hello = alice.olm.encrypt('b', 'salam 👋');
  const received = bob.olm.decrypt(alice.info, hello.type, hello.ciphertext);
  expect(received).toMatchObject({ plaintext: 'salam 👋', isNewSession: true });
  expect(hello.ciphertext).not.toContain('salam');

  const restoredBob = OlmDevice.restore(bob.olm.pickle(), [received.session]);
  const restoredAlice = OlmDevice.restore(alice.olm.pickle(), [{ ...aliceSession, ...hello.session }]);
  const reply = restoredBob.encrypt('a', 'hi');
  expect(reply.type).toBe(1);
  expect(restoredAlice.decrypt(bob.info, reply.type, reply.ciphertext).plaintext).toBe('hi');
});

test('messages arrive when both start a session at the same time or out of order', () => {
  const alice = newDevice('a');
  const bob = newDevice('b');
  alice.olm.startSession(bob.info, bob.claim());
  bob.olm.startSession(alice.info, alice.claim());

  const fromAlice = ['one', 'two', 'three'].map((text) => alice.olm.encrypt('b', text));
  const fromBob = bob.olm.encrypt('a', 'four');

  expect(alice.olm.decrypt(bob.info, fromBob.type, fromBob.ciphertext).plaintext).toBe('four');
  const texts = [2, 0, 1].map((i) => bob.olm.decrypt(alice.info, fromAlice[i]!.type, fromAlice[i]!.ciphertext).plaintext);
  expect(texts).toEqual(['three', 'one', 'two']);
});

test('a key with a wrong signature or owner is refused', () => {
  const alice = newDevice('a');
  const bob = newDevice('b');
  const attacker = newDevice('x');

  const swappedKey = { ...bob.claim(), publicKey: attacker.claim().publicKey };
  expect(() => alice.olm.startSession(bob.info, swappedKey)).toThrow('does not belong');
  expect(() => alice.olm.startSession(bob.info, attacker.claim())).toThrow('does not belong');
});

test('a message from someone pretending to be another device is refused', () => {
  const alice = newDevice('a');
  const bob = newDevice('b');
  const attacker = newDevice('x');
  attacker.olm.startSession(bob.info, bob.claim());
  const forged = attacker.olm.encrypt('b', 'I am Alice');

  expect(() => bob.olm.decrypt(alice.info, forged.type, forged.ciphertext)).toThrow('not sent by');
});

test('both people see the same safety number, and it changes with a new device', async () => {
  const [alice, bob, extra] = [newDevice('a').info, newDevice('b').info, newDevice('x').info];
  const number = await safetyNumber([alice, bob]);

  expect(number).toMatch(/^(\d{5} ){11}\d{5}$/);
  expect(await safetyNumber([bob, alice])).toBe(number);
  expect(await safetyNumber([alice, bob, { ...extra, userId: bob.userId }])).not.toBe(number);
});
