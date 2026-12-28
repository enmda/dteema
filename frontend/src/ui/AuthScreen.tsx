import { type FormEvent, useState } from 'react';
import { ApiError } from '../core/api';
import { app } from '../core/app';
import { useAction } from './useAction';

export function AuthScreen({ notice }: { notice?: string }) {
  const [isNew, setIsNew] = useState(false);
  const { busy, error, run } = useAction();

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const username = String(form.get('username'));
    const password = String(form.get('password'));
    void run(async () => {
      try {
        await (isNew ? app.signUp(username, String(form.get('email')), password) : app.signIn(username, password));
      } catch (cause) {
        throw cause instanceof ApiError && cause.status === 401 ? new Error('Wrong username or password.') : cause;
      }
    });
  }

  return (
    <main className="centered">
      <div className="card auth">
        <p className="brand">dteema</p>
        <h1>{isNew ? 'Create your account' : 'Log in'}</h1>
        <p className="muted">Your messages are encrypted in this browser. The server can't read them.</p>
        {notice && <p className="banner">{notice}</p>}
        <form onSubmit={submit}>
          <label>
            Username
            <input name="username" autoComplete="username" required minLength={isNew ? 3 : 1} maxLength={50} autoFocus />
          </label>
          {isNew && (
            <label>
              Email
              <input name="email" type="email" autoComplete="email" required maxLength={100} />
            </label>
          )}
          <label>
            Password
            <input
              name="password"
              type="password"
              autoComplete={isNew ? 'new-password' : 'current-password'}
              required
              minLength={isNew ? 6 : 1}
              maxLength={100}
            />
          </label>
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <button className="primary" disabled={busy}>
            {isNew ? 'Create account' : 'Log in'}
          </button>
        </form>
        <button className="link" onClick={() => setIsNew(!isNew)}>
          {isNew ? 'I already have an account' : 'Create an account'}
        </button>
      </div>
    </main>
  );
}
