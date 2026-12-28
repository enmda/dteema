import { useEffect, useState } from 'react';
import type { Chat } from '../core/db';
import type { Messenger } from '../core/messenger';
import { safetyNumber } from '../core/safetyNumber';

export type SafetyStatus = 'verified' | 'unverified' | 'changed';

export function useSafetyNumber(chat: Chat, messenger: Messenger): { number?: string; status: SafetyStatus } {
  const [number, setNumber] = useState<string>();
  const devices = messenger.devicesOf(chat.id);

  useEffect(() => {
    if (!devices.some((device) => device.userId === chat.peerId)) {
      return;
    }
    let current = true;
    void safetyNumber(devices).then((result) => current && setNumber(result));
    return () => {
      current = false;
    };
  }, [devices, chat.peerId]);

  if (!chat.verifiedNumber) {
    return { number, status: 'unverified' };
  }
  return { number, status: !number || chat.verifiedNumber === number ? 'verified' : 'changed' };
}

interface Props {
  chat: Chat;
  number: string;
  status: SafetyStatus;
  messenger: Messenger;
  onClose: () => void;
}

export function SafetyNumber({ chat, number, status, messenger, onClose }: Props) {
  return (
    <section className="safety" aria-label="Safety number">
      <h2>Safety number</h2>
      {status === 'changed' && (
        <p className="error">
          It is different from the one you confirmed. That happens when a device is added or removed, but it can also mean
          that someone is trying to read this chat.
        </p>
      )}
      <p>
        Compare this number with {chat.peerName}, in person or on a call. If both of you see the same one, nobody in
        between can read your messages.
      </p>
      <p className="digits">{number}</p>
      <div className="row">
        {status === 'verified' ? (
          <button onClick={() => void messenger.setVerified(chat.id, undefined)}>Mark as not verified</button>
        ) : (
          <button className="primary" onClick={() => void messenger.setVerified(chat.id, number)}>
            The numbers match
          </button>
        )}
        <button onClick={onClose}>Close</button>
      </div>
    </section>
  );
}
