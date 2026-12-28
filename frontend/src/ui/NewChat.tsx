import { type FormEvent, useState } from 'react';
import type { Messenger } from '../core/messenger';
import { useAction } from './useAction';
import { ViewHeader } from './ViewHeader';

const CHAT_ID = /[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}/i;

export const inviteLink = (chatId: string) => `${window.location.origin}/#join=${chatId}`;

// The part after # is not sent to the server
export const inviteFromAddress = () => window.location.hash.match(CHAT_ID)?.[0];

interface Props {
  messenger: Messenger;
  onOpen: (chatId: string) => void;
  onBack: () => void;
}

export function NewChat({ messenger, onOpen, onBack }: Props) {
  const [link, setLink] = useState(() => (inviteFromAddress() ? window.location.href : ''));
  const create = useAction();
  const join = useAction();

  function submit(event: FormEvent) {
    event.preventDefault();
    void join.run(async () => {
      const chatId = link.match(CHAT_ID)?.[0]?.toLowerCase();
      if (!chatId) {
        throw new Error('This is not a dteema invite link.');
      }
      await messenger.joinChat(chatId);
      history.replaceState(null, '', window.location.pathname);
      onOpen(chatId);
    });
  }

  return (
    <>
      <ViewHeader title="New chat" onBack={onBack} />
      <div className="page">
        <section>
          <h2>Invite someone</h2>
          <p>You get a link to send to one person. The first person to open it joins the chat.</p>
          <button
            className="primary"
            disabled={create.busy}
            onClick={() => void create.run(async () => onOpen(await messenger.createChat()))}
          >
            Create invite link
          </button>
          {create.error && (
            <p className="error" role="alert">
              {create.error}
            </p>
          )}
        </section>
        <section>
          <h2>Join with a link</h2>
          <form onSubmit={submit}>
            <label>
              Invite link
              <input value={link} onChange={(event) => setLink(event.target.value)} required />
            </label>
            {join.error && (
              <p className="error" role="alert">
                {join.error}
              </p>
            )}
            <button className="primary" disabled={join.busy}>
              {join.busy ? 'Joining…' : 'Join chat'}
            </button>
          </form>
        </section>
      </div>
    </>
  );
}
