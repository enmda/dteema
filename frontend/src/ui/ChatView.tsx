import { type FormEvent, Fragment, type KeyboardEvent, useEffect, useRef, useState } from 'react';
import type { Chat, Message } from '../core/db';
import { MAX_MESSAGE_LENGTH } from '../core/messenger';
import { formatDay, formatTime } from './format';
import { inviteLink } from './NewChat';
import { SafetyNumber, useSafetyNumber } from './SafetyNumber';
import { useAction } from './useAction';
import { ViewHeader } from './ViewHeader';
import type { ReadyState } from './Workspace';

const PEER_CHECK_INTERVAL_MS = 4000;

export function ChatView({ chat, state, onBack }: { chat: Chat; state: ReadyState; onBack: () => void }) {
  const { messenger, user } = state;
  const messages = state.messages.filter((message) => message.chatId === chat.id);
  const connection = state.connections[chat.id];
  const hasPeer = chat.peerId !== undefined;
  const { number, status } = useSafetyNumber(chat, messenger);
  const [showSafety, setShowSafety] = useState(false);
  const end = useRef<HTMLDivElement>(null);

  // Poll until someone joins
  useEffect(() => {
    const refresh = () => void messenger.refreshChat(chat.id).catch(() => undefined);
    refresh();
    if (!hasPeer) {
      const timer = setInterval(refresh, PEER_CHECK_INTERVAL_MS);
      return () => clearInterval(timer);
    }
  }, [messenger, chat.id, hasPeer]);

  useEffect(() => {
    end.current?.scrollIntoView({ block: 'end' });
    void messenger.markRead(chat.id);
  }, [messenger, chat.id, messages.length]);

  return (
    <>
      <ViewHeader title={chat.peerName ?? 'New chat'} onBack={onBack}>
        {number && (
          <button className={`safety-status ${status}`} aria-expanded={showSafety} onClick={() => setShowSafety(!showSafety)}>
            {{ verified: 'Verified', unverified: 'Not verified', changed: 'Safety number changed' }[status]}
          </button>
        )}
      </ViewHeader>
      {showSafety && number && (
        <SafetyNumber chat={chat} number={number} status={status} messenger={messenger} onClose={() => setShowSafety(false)} />
      )}
      {connection === 'connecting' && <p className="banner">Connecting… Messages you write now are sent afterwards.</p>}
      {connection === 'refused' && <p className="banner warning">The server closed this chat for this device.</p>}

      <div className="messages" role="log" aria-label="Messages">
        {!hasPeer && <Invite chatId={chat.id} />}
        {messages.map((message, index) => {
          const isNewDay = formatDay(message.createdAt) !== formatDay(messages[index - 1]?.createdAt ?? 0);
          return (
            <Fragment key={message.key}>
              {isNewDay && <p className="day">{formatDay(message.createdAt)}</p>}
              <MessageItem
                message={message}
                isOwn={message.senderId === user.id}
                onRetry={() => void messenger.retry(message.key)}
              />
            </Fragment>
          );
        })}
        <div ref={end} />
      </div>

      <Composer disabled={!hasPeer || connection === 'refused'} onSend={(text) => messenger.send(chat.id, text)} />
    </>
  );
}

function Invite({ chatId }: { chatId: string }) {
  const [copied, setCopied] = useState(false);
  const { error, run } = useAction();
  const link = inviteLink(chatId);

  return (
    <section className="invite">
      <h2>Send this link to one person</h2>
      <p>The first person to open it joins the chat. You can write once they are here.</p>
      <div className="row">
        <input readOnly value={link} aria-label="Invite link" onFocus={(event) => event.target.select()} />
        <button
          className="primary"
          onClick={() =>
            void run(async () => {
              await navigator.clipboard.writeText(link);
              setCopied(true);
            })
          }
        >
          {copied ? 'Copied' : 'Copy link'}
        </button>
      </div>
      {error && <p className="error">Couldn't copy. Select the link and copy it yourself.</p>}
    </section>
  );
}

function MessageItem({ message, isOwn, onRetry }: { message: Message; isOwn: boolean; onRetry: () => void }) {
  if (message.kind === 'notice') {
    return <p className="notice">{message.text}</p>;
  }
  return (
    <div className={isOwn ? 'message own' : 'message'}>
      {message.kind === 'unreadable' ? (
        <p className="unreadable">This message couldn't be decrypted. Ask for it to be sent again.</p>
      ) : (
        <p>{message.text}</p>
      )}
      <footer>
        {message.status === 'sending' ? 'Sending…' : <time>{formatTime(message.createdAt)}</time>}
      </footer>
      {message.status === 'failed' && (
        <p className="error" role="alert">
          Not sent. {message.error}{' '}
          <button className="link" onClick={onRetry}>
            Try again
          </button>
        </p>
      )}
    </div>
  );
}

function Composer({ disabled, onSend }: { disabled: boolean; onSend: (text: string) => Promise<void> }) {
  const [text, setText] = useState('');
  const { error, run } = useAction();

  function send() {
    const trimmed = text.trim();
    if (!trimmed || disabled) {
      return;
    }
    void run(async () => {
      await onSend(trimmed);
      setText('');
    });
  }

  function handleKey(event: KeyboardEvent) {
    // isComposing: IME input
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      send();
    }
  }

  return (
    <form
      className="composer"
      onSubmit={(event: FormEvent) => {
        event.preventDefault();
        send();
      }}
    >
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <textarea
        value={text}
        onChange={(event) => setText(event.target.value)}
        onKeyDown={handleKey}
        rows={1}
        maxLength={MAX_MESSAGE_LENGTH}
        disabled={disabled}
        placeholder="Write a message"
        aria-label="Message"
      />
      <button className="primary" disabled={disabled || !text.trim()}>
        Send
      </button>
    </form>
  );
}
