# dteema web client

React + TypeScript + Vite. Messages are encrypted and decrypted here, in the browser, with Olm (the `vodozemac` library).

## Run it

You need Node.js 22.12 or newer (`sudo dnf install nodejs` on Fedora).

1. Start the database: `docker compose up -d postgres` in the project root.
2. Start the backend: `./gradlew bootRun` in `dteema/`.
3. Start the client in this folder:

```sh
npm install
npm run dev
```

Open http://localhost:5173. To try a chat alone, open the invite link in a **private window** or another browser and create a second account there. Two normal tabs share the same keys, so only one can be open.

If the backend runs elsewhere, set `BACKEND_URL`, for example `BACKEND_URL=http://localhost:9090 npm run dev`.

| Command | What it does |
|---|---|
| `npm test` | Tests the encryption code |
| `npm run build` | Checks types and writes the finished site to `dist/` |

## Where things are

| File in `src/core` | Job |
|---|---|
| `olm.ts` | Keys, encrypting and decrypting |
| `messenger.ts` | Sending, receiving and storing messages |
| `connection.ts` | WebSocket with automatic reconnect |
| `app.ts` | Login and device registration |
| `api.ts`, `db.ts` | Backend calls, and browser storage (IndexedDB) |
| `safetyNumber.ts` | The number two people compare |

The screens are in `src/ui`. The backend's side is described in `docs/e2ee-protocol.md`.

## Know before using it for real

- **It needs HTTPS** anywhere except `localhost`. Browsers block the encryption features otherwise.
- **Keys and messages are stored unprotected in the browser profile.** Someone who can use your computer account can read them.
- **Clearing site data deletes the messages for good.** There is no backup.
