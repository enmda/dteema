import { type ReactNode, useSyncExternalStore } from 'react';
import { app } from '../core/app';
import { AuthScreen } from './AuthScreen';
import { DeviceList } from './Devices';
import { Workspace } from './Workspace';

export function Root() {
  const state = useSyncExternalStore(app.subscribe, app.getState);

  switch (state.phase) {
    case 'loading':
      return <Notice title="Opening your chats…" />;
    case 'signedOut':
      return <AuthScreen notice={state.notice} />;
    case 'otherTab':
      return (
        <Notice title="dteema is open in another tab">
          <p>Only one tab can use this device's keys at a time. Close the other tab, then try again.</p>
          <button className="primary" onClick={() => void app.start()}>
            Try again
          </button>
        </Notice>
      );
    case 'failed':
      return (
        <Notice title="dteema couldn't start">
          <p role="alert">{state.error}</p>
          <div className="row">
            <button className="primary" onClick={() => void app.start()}>
              Try again
            </button>
            <button onClick={() => void app.signOut()}>Log out</button>
          </div>
        </Notice>
      );
    case 'tooManyDevices':
      return (
        <Notice title="You already have 5 devices">
          <p>Remove one you no longer use to continue here. That device is logged out.</p>
          <DeviceList devices={state.devices} />
          <button onClick={() => void app.signOut()}>Log out</button>
        </Notice>
      );
    case 'ready':
      return <Workspace state={state} />;
  }
}

function Notice({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <main className="centered">
      <div className="card">
        <h1>{title}</h1>
        {children}
      </div>
    </main>
  );
}
