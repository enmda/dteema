import { useState } from 'react';
import type { AppState } from '../core/app';
import type { Chat, Message } from '../core/db';
import { ChatView } from './ChatView';
import { Devices } from './Devices';
import { formatTime } from './format';
import { inviteFromAddress, NewChat } from './NewChat';
import { Posts } from './Posts';

export type ReadyState = Extract<AppState, { phase: 'ready' }>;

type View = { name: 'chat'; id: string } | { name: 'new' } | { name: 'posts' } | { name: 'devices' };

export function Workspace({ state }: { state: ReadyState }) {
  const [view, setView] = useState<View | undefined>(() => (inviteFromAddress() ? { name: 'new' } : undefined));
  const openChat = view?.name === 'chat' ? state.chats.find((chat) => chat.id === view.id) : undefined;
  const goBack = () => setView(undefined);

  return (
    <div className={view ? 'workspace has-view' : 'workspace'}>
      <aside className="sidebar">
        <header>
          <p className="brand">dteema</p>
          <p className="muted">{state.user.username}</p>
        </header>
        <button className="primary" onClick={() => setView({ name: 'new' })}>
          New chat
        </button>
        <nav aria-label="Chats" className="chat-list">
          {sortChats(state).map(({ chat, last, unread }) => (
            <button
              key={chat.id}
              className="chat-item"
              aria-current={openChat?.id === chat.id}
              onClick={() => setView({ name: 'chat', id: chat.id })}
            >
              <span className="chat-name">{chat.peerName ?? 'Waiting for someone to join'}</span>
              {last && <time>{formatTime(last.createdAt)}</time>}
              <span className="chat-preview">{last ? preview(last, state.user.id) : 'No messages yet'}</span>
              {unread > 0 && (
                <span className="unread" aria-label={`${unread} unread`}>
                  {unread}
                </span>
              )}
            </button>
          ))}
          {state.chats.length === 0 && <p className="muted">Your chats will appear here.</p>}
        </nav>
        <nav aria-label="More" className="more">
          <button aria-current={view?.name === 'posts'} onClick={() => setView({ name: 'posts' })}>
            Posts
          </button>
          <button aria-current={view?.name === 'devices'} onClick={() => setView({ name: 'devices' })}>
            Devices
          </button>
        </nav>
      </aside>

      <main className="view">
        {openChat && <ChatView key={openChat.id} chat={openChat} state={state} onBack={goBack} />}
        {view?.name === 'new' && (
          <NewChat messenger={state.messenger} onOpen={(id) => setView({ name: 'chat', id })} onBack={goBack} />
        )}
        {view?.name === 'posts' && <Posts api={state.api} onBack={goBack} />}
        {view?.name === 'devices' && <Devices api={state.api} deviceId={state.deviceId} onBack={goBack} />}
        {!view && <p className="empty muted">Choose a chat, or start a new one.</p>}
      </main>
    </div>
  );
}

function sortChats({ chats, messages, user }: ReadyState) {
  return chats
    .map((chat: Chat) => {
      const own = messages.filter((message) => message.chatId === chat.id);
      return {
        chat,
        last: own.findLast((message) => message.kind !== 'notice'),
        unread: own.filter(
          (message) =>
            message.kind !== 'notice' && message.senderId !== user.id && message.createdAt > chat.lastReadAt,
        ).length,
      };
    })
    .sort((a, b) => (b.last?.createdAt ?? b.chat.createdAt) - (a.last?.createdAt ?? a.chat.createdAt));
}

function preview(message: Message, userId: string): string {
  if (message.kind === 'unreadable') {
    return 'Unreadable message';
  }
  return message.senderId === userId ? `You: ${message.text}` : message.text;
}
