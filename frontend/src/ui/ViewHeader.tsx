import type { ReactNode } from 'react';

export function ViewHeader({ title, onBack, children }: { title: string; onBack: () => void; children?: ReactNode }) {
  return (
    <header className="view-header">
      <button className="back" onClick={onBack} aria-label="Back to chats">
        ←
      </button>
      <h1>{title}</h1>
      {children}
    </header>
  );
}
