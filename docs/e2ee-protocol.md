# End-to-end encrypted chat: what the client must do

Clients encrypt with **Olm** (Double Ratchet). The server stores public keys and passes on encrypted messages. It never receives private keys or readable text.

All REST calls need `Authorization: Bearer <accessToken>`. Request and response formats are in Swagger (`/swagger-ui.html`).

## 1. Register the device

After login, create an Olm account in the browser and call `POST /api/devices` with:

- `refreshToken` from this login, which links the device to it
- `identityKey` (Curve25519) and `signingKey` (Ed25519)
- `fallbackKey` and up to 100 `oneTimeKeys`, each as `{keyId, publicKey, signature}`

`signature` is the Ed25519 signature over the `publicKey` text exactly as sent (`account.sign(publicKey)` in Olm). A user can have 5 devices.

Save the returned device `id`. When logging in again on the same device, send it as `deviceId` to `/api/auth/login` so the device keeps its keys.

## 2. Start an encrypted session

1. `GET /api/chat/sessions/{sessionId}/devices` lists all devices in the chat, including your own.
2. `POST /api/chat/sessions/{sessionId}/keys/claim` with `{deviceIds}` returns one key per device. Only claim for devices you have no Olm session with, because each one-time key is used up.
3. **Check each signature in the client**, then create an outbound Olm session.

When `oneTimeKeyCount` in `GET /api/devices` gets low, upload more with `POST /api/devices/{deviceId}/keys`. If `fallback` was true in a claim, the device had run out.

## 3. Send and receive

Connect to `/ws/chat/{sessionId}?deviceId=<id>&access_token=<token>`. Connecting also joins the chat. `GET /api/chat/sessions` lists the chats a user is in, which a new device needs to know where to connect.

Send one envelope for **every other device** in the chat, including your own other devices:

```json
{"messageId": "<new UUID>", "envelopes": [{"deviceId": "<id>", "type": 0, "ciphertext": "<base64>"}]}
```

`type` and `ciphertext` are the `type` and `body` that Olm returns. Ciphertext is limited to 16384 characters.

The server answers with one of:

| `type` | Meaning |
|---|---|
| `SENT` | Stored for every recipient device |
| `MESSAGE` | A message for you, in `envelope` |
| `ERROR` | Rejected. If `missingDevices` or `unknownDevices` is set, refresh the device list, encrypt again and resend |

If the connection drops before `SENT`, resend the same `messageId` with the same envelopes. Receivers must ignore a `messageId` they already have from that sender device.

## 4. Confirm what you received

1. On start, and after reconnecting, call `GET /api/devices/{deviceId}/envelopes` for messages that arrived while offline. Repeat until it is empty.
2. Decrypt and save each message locally, **then** call `POST /api/devices/{deviceId}/envelopes/ack` with `{envelopeIds}`.

The server deletes an envelope once it is confirmed. The device then holds the only copy, so chat history lives on the devices.

## What this does not protect

- The server still sees who talks to whom, when, and the size of each message.
- The server hands out the keys, so a compromised server could add a fake device. Clients should let users compare identity keys (a "safety number") and warn when a new device appears.
- In a browser, the server also delivers the code that encrypts. This is weaker than an installed app.
- Posts are not encrypted.
