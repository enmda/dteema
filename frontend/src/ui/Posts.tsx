import { type FormEvent, useEffect, useState } from 'react';
import type { Api, Page, Post } from '../core/api';
import { formatDateTime } from './format';
import { useAction } from './useAction';
import { ViewHeader } from './ViewHeader';

export function Posts({ api, onBack }: { api: Api; onBack: () => void }) {
  const [posts, setPosts] = useState<Post[]>([]);
  const [lastPage, setLastPage] = useState<Page<Post>>();
  const [text, setText] = useState('');
  const feed = useAction();
  const publish = useAction();

  async function load(page: number) {
    const result = await api.feed(page);
    setLastPage(result);
    // Skip posts already shown
    setPosts((shown) => {
      const known = new Set(page === 0 ? [] : shown.map((post) => post.id));
      return [...(page === 0 ? [] : shown), ...result.content.filter((post) => !known.has(post.id))];
    });
  }

  useEffect(() => {
    void feed.run(() => load(0));
  }, [api]);

  function submit(event: FormEvent) {
    event.preventDefault();
    void publish.run(async () => {
      const post = await api.createPost(text.trim());
      setPosts((shown) => [post, ...shown]);
      setText('');
    });
  }

  return (
    <>
      <ViewHeader title="Posts" onBack={onBack} />
      <div className="page">
        <form onSubmit={submit}>
          <label>
            New post
            <textarea value={text} onChange={(event) => setText(event.target.value)} rows={3} maxLength={5000} />
          </label>
          <p className="muted">Everyone on dteema can read posts. They are not encrypted.</p>
          {publish.error && (
            <p className="error" role="alert">
              {publish.error}
            </p>
          )}
          <button className="primary" disabled={publish.busy || !text.trim()}>
            Post
          </button>
        </form>
        {feed.error && (
          <p className="error" role="alert">
            {feed.error}
          </p>
        )}
        {lastPage && posts.length === 0 && <p className="muted">No posts yet. Write the first one.</p>}
        {posts.map((post) => (
          <article key={post.id} className="post">
            <header>
              <strong>{post.authorUsername}</strong>
              <time>{formatDateTime(post.createdAt)}</time>
            </header>
            <p>{post.content}</p>
          </article>
        ))}
        {lastPage && !lastPage.last && (
          <button disabled={feed.busy} onClick={() => void feed.run(() => load(lastPage.page + 1))}>
            Show more
          </button>
        )}
      </div>
    </>
  );
}
