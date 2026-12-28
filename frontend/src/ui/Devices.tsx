import { useEffect, useState } from 'react';
import type { Api, OwnDevice } from '../core/api';
import { app } from '../core/app';
import { formatDateTime } from './format';
import { useAction } from './useAction';
import { ViewHeader } from './ViewHeader';

export function Devices({ api, deviceId, onBack }: { api: Api; deviceId: string; onBack: () => void }) {
  const [devices, setDevices] = useState<OwnDevice[]>();
  const { error, run } = useAction();
  const load = async () => setDevices(await api.devices());

  useEffect(() => {
    void run(load);
  }, [api]);

  return (
    <>
      <ViewHeader title="Devices" onBack={onBack} />
      <div className="page">
        <section>
          <p>
            Messages are encrypted separately for each device. Remove any device you don't recognize. Your messages are
            stored only on your devices.
          </p>
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          {devices && <DeviceList devices={devices} deviceId={deviceId} onRemoved={() => void run(load)} />}
        </section>
        <section>
          <h2>Log out</h2>
          <p>Your messages and keys stay in this browser, so you can continue after logging in again.</p>
          <button onClick={() => void app.signOut()}>Log out</button>
        </section>
      </div>
    </>
  );
}

interface ListProps {
  devices: OwnDevice[];
  deviceId?: string;
  onRemoved?: () => void;
}

export function DeviceList({ devices, deviceId, onRemoved }: ListProps) {
  const { busy, error, run } = useAction();

  function remove(device: OwnDevice) {
    const question =
      device.id === deviceId
        ? 'Remove this device? All messages stored in this browser are deleted for good.'
        : `Remove ${device.name ?? 'this device'}? It is logged out and stops receiving messages.`;
    if (window.confirm(question)) {
      void run(async () => {
        await app.removeDevice(device.id);
        onRemoved?.();
      });
    }
  }

  return (
    <>
      <ul className="devices">
        {devices.map((device) => (
          <li key={device.id}>
            <div>
              <strong>{device.name ?? 'Unnamed device'}</strong>
              {device.id === deviceId && <span className="tag">This device</span>}
              <p className="muted">Added {formatDateTime(device.createdAt)}</p>
            </div>
            <button disabled={busy} onClick={() => remove(device)}>
              Remove
            </button>
          </li>
        ))}
      </ul>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </>
  );
}
