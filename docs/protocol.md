# Protocol

This document defines how the Android app and the server talk to each other: the HTTP endpoints, the WebSocket connection and every message, with JSON examples. The Kotlin types live in the `shared` module, so client and server always agree on the format ([T3](decisions.md#t3)).

> **Status:** implemented – protocol version 1. This document matches the messages in the `shared` module.

## Contents

1. [Conventions](#1-conventions)
2. [HTTP API](#2-http-api)
3. [WebSocket connection](#3-websocket-connection)
4. [Client → server messages](#4-client--server-messages)
5. [Server → client messages](#5-server--client-messages)
6. [Operations](#6-operations)
7. [Rejection reasons](#7-rejection-reasons)
8. [Example session](#8-example-session)

---

## 1. Conventions

- **Format:** JSON, encoded with kotlinx.serialization.
- **Message type:** every WebSocket message has a `type` field (the class discriminator of a `sealed` hierarchy).
- **IDs:** houses, members, cards, strokes and list items use **UUIDs**. Entity IDs are generated on the phone, so an optimistically added entity has its ID immediately ([D10](decisions.md#d10)).
- **Sequence numbers:** `seq` is a 64-bit integer assigned by the server, increasing by one per accepted change within a house ([S1](decisions.md#s1)).
- **Mutation IDs:** a mutation is identified by `(clientId, mutationId)`. `clientId` is a random UUID created when the app starts; `mutationId` counts up from 1 for that client ([D10](decisions.md#d10)).
- **Coordinates:** board units on a 1000 × 1600 board; cards are 200 × 200 ([D7](decisions.md#d7)).
- **Time values:** milliseconds.

## 2. HTTP API

All endpoints are under `/api`. Endpoints that need a member identity use `Authorization: Bearer <token>` ([D17](decisions.md#d17)).

### Create a house

`POST /api/houses`

```json
{ "houseName": "Flat on Main Street", "displayName": "Anna" }
```

`201 Created`

```json
{
  "houseId": "5f0c…",
  "houseName": "Flat on Main Street",
  "memberId": "a1b2…",
  "inviteCode": "K7Q2XMPA",
  "token": "x9Fq…"
}
```

### Join a house

`POST /api/houses/join`

```json
{ "inviteCode": "K7Q2XMPA", "displayName": "Ben" }
```

`200 OK`

```json
{ "houseId": "5f0c…", "houseName": "Flat on Main Street", "memberId": "c3d4…", "inviteCode": "K7Q2XMPA", "token": "p0Lm…" }
```

`inviteCode` comes back cleaned (upper case, no spaces), so every member can show it and invite others. `houseName` is the trimmed name the house was created with; the app shows it in the board header ([D70](decisions.md#d70)).

The token is returned **only once**. The server stores only its hash ([T10](decisions.md#t10)); the app stores it encrypted ([D18](decisions.md#d18)).

`houseName` and `displayName` are trimmed and must be 1–40 characters long. The invite code has 8 characters; it may be entered in lower case and with spaces or dashes ([D34](decisions.md#d34)).

### Leave a house

`POST /api/houses/leave` with `Authorization: Bearer <token>` and no body.

`204 No Content`

The server deletes the member, and with it the hash of the token, so every new request with the token fails at once. A WebSocket that is already open is not closed by the server; the app closes it after leaving. The board of the house stays for the others. A token the server no longer knows gets `401`, which the app also treats as having left ([D58](decisions.md#d58)).

### Errors

Every error response has the same shape:

```json
{ "error": "INVITE_CODE_NOT_FOUND", "message": "No house uses this invite code." }
```

| Status | `error` | When |
|---|---|---|
| `400` | `INVALID_REQUEST` | Missing or invalid fields |
| `401` | `UNAUTHORIZED` | Missing or unknown token |
| `404` | `INVITE_CODE_NOT_FOUND` | Wrong invite code |
| `413` | `REQUEST_TOO_LARGE` | Request body larger than 16 KB ([D35](decisions.md#d35)) |
| `429` | `TOO_MANY_REQUESTS` | Too many attempts from one IP address ([D34](decisions.md#d34)) |
| `500` | `INTERNAL_ERROR` | Unexpected server error; the details go only to the server log |

## 3. WebSocket connection

**Endpoint:** `GET /ws` (upgraded to WebSocket)

**Authentication:** the `Authorization: Bearer <token>` header on the handshake. An invalid token is answered with `401` and the connection never opens. The house is derived from the token, so it is not part of the URL ([D17](decisions.md#d17)).

**Message size:** at most 16 KB; a larger message closes the connection with code `1009` ([D36](decisions.md#d36)).

**Keep-alive:** both sides ping every 15 s; the server closes a connection that does not answer within 15 s ([D16](decisions.md#d16)).

**Lifecycle:**

```mermaid
sequenceDiagram
    participant App
    participant Server

    App->>Server: WebSocket handshake + Authorization header
    Server-->>App: 101 Switching Protocols
    App->>Server: hello { clientId, lastSeq }
    App->>Server: resend pending mutations, right after hello
    Server-->>App: sync (catch-up) or snapshot (full state)
    Note over App,Server: live session: mutations, ops, locks, presence
    App--xServer: app in background for 5 s → close
```

## 4. Client → server messages

### `hello`

The first message after the connection opens.

```json
{ "type": "hello", "clientId": "e5f6…", "lastSeq": 120, "protocolVersion": 1 }
```

`lastSeq` is `0` for a device that has never synced. `protocolVersion` is the version of this protocol the app speaks; a missing value counts as `0`. An app older than the oldest version the server supports gets the `UPDATE_REQUIRED` [error](#error) ([D72](decisions.md#d72)).

### `mutation`

A change to the board. The `op` field is one of the [operations](#6-operations).

```json
{
  "type": "mutation",
  "mutationId": 7,
  "op": { "type": "card.add", "cardId": "9a8b…", "cardType": "TEXT", "x": 400.0, "y": 700.0, "color": "YELLOW" }
}
```

A `card.setText` mutation also carries `expectedText`, the text the phone saw before the change, its own unconfirmed changes included. The server refuses the change with `TEXT_CHANGED` when the card's text is different by then, so a change sent again after a lost connection cannot overwrite someone else's ([D83](decisions.md#d83)). A mutation without `expectedText`, from an older app, is not checked. The field stays in the mutation; the operation the server saves and sends to the others does not have it.

```json
{ "type": "mutation", "mutationId": 9, "op": { "type": "card.setText", "cardId": "9a8b…", "text": "Buy milk" }, "expectedText": "Buy" }
```

### `lock.acquire` / `lock.renew` / `lock.release`

Locks protect text editing, drawing, list editing and moving a card ([S2](decisions.md#s2)). The holder renews every 5 s; a lock expires after 15 s without renewal ([D16](decisions.md#d16)).

```json
{ "type": "lock.acquire", "cardId": "9a8b…", "purpose": "EDIT_TEXT" }
```

`purpose` is `EDIT_TEXT`, `DRAW`, `EDIT_LIST` or `MOVE`. `DRAW` (drawing cards only) and `EDIT_LIST` (list cards only) are shared: several phones may hold them on one card at once. `EDIT_TEXT` and `MOVE` are held by one phone, and no lock is granted next to a lock of another purpose ([D48](decisions.md#d48), [D52](decisions.md#d52)).

```json
{ "type": "lock.renew", "cardId": "9a8b…", "purpose": "DRAW" }
```

```json
{ "type": "lock.release", "cardId": "9a8b…" }
```

### `drag` *(transient)*

The current position of a card being dragged, sent about every 50 ms. Forwarded to others, never stored ([T9](decisions.md#t9)). The final position is sent as a `card.move` mutation.

```json
{ "type": "drag", "cardId": "9a8b…", "x": 412.5, "y": 688.0 }
```

### `stroke.progress` *(transient)*

The whole stroke drawn so far, sent at most every 50 ms while the finger moves ([T9](decisions.md#t9)). It carries all points, not only the new ones, so a phone that joins in the middle sees the whole stroke and a receiver only replaces the previous version. At most 300 points ([D50](decisions.md#d50)). Forwarded, never stored, and needs no lock ([S3](decisions.md#s3)). The finished stroke is sent as a `stroke.add` mutation with the same `strokeId`, which replaces the live one on the other phones.

```json
{ "type": "stroke.progress", "cardId": "3c4d…", "strokeId": "7e8f…", "points": [[12, 30], [14, 31]], "color": "RED", "width": 4.0 }
```

## 5. Server → client messages

### `sync`

The reply to `hello` when the gap is small: the missed operations in order ([S7](decisions.md#s7)).

```json
{
  "type": "sync",
  "ops": [ { "seq": 121, "memberId": "c3d4…", "op": { "type": "card.move", "cardId": "9a8b…", "x": 300.0, "y": 650.0 } } ],
  "lastMutationId": 6,
  "presence": [ { "memberId": "c3d4…", "displayName": "Ben" } ],
  "locks": [ { "cardId": "9a8b…", "holderMemberIds": ["c3d4…"] } ]
}
```

`lastMutationId` is the last mutation of **this client** that the server has processed – applied or rejected. The app drops every pending mutation with an ID ≤ this value ([D10](decisions.md#d10)). It does not resend anything here: pending mutations were already resent right after `hello`, so a new change can never overtake an older one.

### `snapshot`

The reply to `hello` when more than 500 changes are missing or the device has never synced: the whole board ([D16](decisions.md#d16)).

```json
{
  "type": "snapshot",
  "seq": 950,
  "board": {
    "cards": [
      { "id": "9a8b…", "type": "TEXT", "x": 300.0, "y": 650.0, "z": 948, "color": "YELLOW", "text": "Buy milk" },
      { "id": "1f2e…", "type": "LIST", "x": 520.0, "y": 120.0, "z": 950, "color": "BLUE", "title": "Shopping",
        "items": [ { "id": "aa11…", "text": "Bread", "checked": false, "sortKey": "a0" } ] }
    ]
  },
  "lastMutationId": 6,
  "presence": [ ],
  "locks": [ ]
}
```

### `op`

A change accepted by the server, broadcast to **everyone in the house**, including the author. For the author it is the confirmation of their mutation.

```json
{
  "type": "op",
  "seq": 121,
  "memberId": "a1b2…",
  "clientId": "e5f6…",
  "mutationId": 7,
  "op": { "type": "card.add", "cardId": "9a8b…", "cardType": "TEXT", "x": 400.0, "y": 700.0, "color": "YELLOW" }
}
```

### `reject`

Sent **only to the author** when a mutation is refused. The app removes it from the pending list and shows a message.

```json
{ "type": "reject", "mutationId": 8, "reason": "CARD_LIMIT" }
```

See [Rejection reasons](#7-rejection-reasons). The app shows its own translated message for each reason.

### `lock.granted` / `lock.denied`

```json
{ "type": "lock.granted", "cardId": "9a8b…", "expiresInMs": 15000 }
```

```json
{ "type": "lock.denied", "cardId": "9a8b…", "holderName": "Ben" }
```

`lock.denied` is also the answer to `lock.renew` for a lock this phone no longer holds, for example one that expired: the app stops editing the card. `holderName` is left out when nobody else holds the card. The one exception is an expired `DRAW` lock: it works like `lock.acquire`, so the phone gets it back unless someone is moving the card ([D48](decisions.md#d48)).

After a reconnect, a pending change that needs a lock the app has already given back is sent between its own `lock.acquire` and `lock.release`.

### `lock.changed`

Broadcast whenever a lock is taken, released or expires, so every app can show who is editing.

```json
{ "type": "lock.changed", "cardId": "9a8b…", "holderMemberIds": ["c3d4…"] }
```

`holderMemberIds` lists everyone who holds a lock on the card and is empty when the card is free again.

### `presence`

Sent to the others when someone connects or disconnects. The connecting phone gets the list in `snapshot` / `sync`. Who is using a card comes from its lock, not from presence ([D45](decisions.md#d45)).

```json
{
  "type": "presence",
  "members": [
    { "memberId": "a1b2…", "displayName": "Anna" },
    { "memberId": "c3d4…", "displayName": "Ben" }
  ]
}
```

Only connected members are listed ([D16](decisions.md#d16)).

### `drag` / `stroke.progress` *(transient)*

Forwarded to everyone except the sender, with the sender's `memberId` added. `stroke.progress` is forwarded only when the same stroke would be accepted as `stroke.add`, so a stroke that will be refused is never shown. A phone keeps one live stroke per member and forgets it when its `stroke.add` arrives, when the lock of its card changes (the card was closed, also half way through a stroke), when its card is deleted, when its author is no longer in `presence`, and when the connection is lost. A phone skips a kind of message it does not know (sent by a newer server), but disconnects on a known kind it cannot read, because skipping a change would leave it with a different board.

```json
{ "type": "drag", "memberId": "a1b2…", "cardId": "9a8b…", "x": 412.5, "y": 688.0 }
```

### `error`

`INVALID_MESSAGE` means a protocol violation: a message that cannot be read, a first message that is not `hello`, or a `clientId` or `cardId` that is not a UUID. The server sends this and closes the connection; the app reconnects and starts over with `hello`. A gap in `mutationId` is not an error ([D31](decisions.md#d31)).

```json
{ "type": "error", "code": "INVALID_MESSAGE" }
```

`UPDATE_REQUIRED` means the `protocolVersion` in `hello` is older than the oldest version the server supports. The server sends this and closes the connection; the app does not reconnect and asks the user to install a newer version ([D72](decisions.md#d72)).

```json
{ "type": "error", "code": "UPDATE_REQUIRED" }
```

## 6. Operations

Operations are the only way to change the board. They are sent inside `mutation`, stored in the operation log and broadcast inside `op`. The same `sealed interface BoardOperation` is used by the client reducer and the server.

| `type` | Fields | Rules |
|---|---|---|
| `card.add` | `cardId`, `cardType` (`TEXT` / `DRAWING` / `LIST`), `x`, `y`, `color` | Rejected when the board has 40 cards ([D7](decisions.md#d7)) |
| `card.move` | `cardId`, `x`, `y` | Requires the `MOVE` lock; position is clamped to the board |
| `card.setText` | `cardId`, `text` | Text cards only; at most 500 characters ([D27](decisions.md#d27)); requires the `EDIT_TEXT` lock; refused with `TEXT_CHANGED` when the mutation's `expectedText` is not the current text ([D83](decisions.md#d83)) |
| `card.setColor` | `cardId`, `color` (`YELLOW` / `PINK` / `BLUE` / `GREEN`) | Any card type; no lock, last write wins ([D29](decisions.md#d29)) |
| `card.setTitle` | `cardId`, `title` | List cards only; at most 100 characters ([D50](decisions.md#d50)); no lock needed, last write wins ([D51](decisions.md#d51)) |
| `card.delete` | `cardId` | Refused with `LOCKED` while another phone holds a valid lock on the card, for editing or moving ([S4](decisions.md#s4), [D45](decisions.md#d45)); soft delete |
| `card.restore` | `cardId`; `card` is added by the server | Undo of a deletion ([D59](decisions.md#d59)). The phone sends only `cardId`; the server takes the deleted card with its strokes and items from the database and broadcasts it in `card`. Refused with `NOT_FOUND` when no deleted card has this ID (also when the card is on the board), `CARD_LIMIT` or `BOARD_STROKE_LIMIT` when there is no room; no lock needed |
| `stroke.add` | `cardId`, `strokeId`, `points`, `color`, `width` | Drawing cards only; points are `[x, y]` pairs of whole numbers in card coordinates (0–200); width 1–20; no lock needed ([S3](decisions.md#s3)); limits in [D50](decisions.md#d50) |
| `stroke.delete` | `cardId`, `strokeId` | Deleting an already deleted stroke is ignored ([S3](decisions.md#s3)) |
| `item.add` | `cardId`, `itemId`, `text`, `sortKey` | List cards only; at most 50 items and 200 characters ([D50](decisions.md#d50)); the sort key must be valid for the fractional indexing library ([D53](decisions.md#d53)) and at most 100 characters long ([D54](decisions.md#d54)); no lock needed |
| `item.setText` | `cardId`, `itemId`, `text` | At most 200 characters; last write wins ([D51](decisions.md#d51)); a change to an already deleted item is ignored |
| `item.check` | `cardId`, `itemId`, `checked` | Last write wins ([S5](decisions.md#s5)); a change to an already deleted item is ignored |
| `item.move` | `cardId`, `itemId`, `sortKey` | New fractional key between the new neighbours ([D20](decisions.md#d20)), sent once when the item is dropped ([D55](decisions.md#d55)); the key must be valid and at most 100 characters long ([D53](decisions.md#d53), [D54](decisions.md#d54)); no lock needed; last write wins; moving an already deleted item is ignored |
| `item.delete` | `cardId`, `itemId` | Soft delete; deleting an already deleted item is ignored |

**z-order:** a card's `z` is set by the server to the `seq` of its last `card.add`, `card.move` or `card.restore` ([D7](decisions.md#d7)).

Example – adding a stroke:

```json
{
  "type": "stroke.add",
  "cardId": "3c4d…",
  "strokeId": "7e8f…",
  "points": [[12, 30], [14, 31], [18, 33]],
  "color": "BLACK",
  "width": 4.0
}
```

## 7. Rejection reasons

| `reason` | Meaning |
|---|---|
| `CARD_LIMIT` | The board already has 40 cards |
| `CARD_STROKE_LIMIT` | The drawing card already has 150 strokes ([D50](decisions.md#d50)) |
| `BOARD_STROKE_LIMIT` | The whole board already has 600 strokes ([D50](decisions.md#d50)) |
| `LOCKED` | The required lock is held by someone else or has expired |
| `NOT_FOUND` | The card, stroke or item does not exist or was deleted |
| `INVALID` | The operation does not fit the card type or has invalid values, or the database refused to save it ([D87](decisions.md#d87)) |
| `TEXT_CHANGED` | The card's text is not the `expectedText` of the mutation: someone changed it after the phone saw it ([D83](decisions.md#d83)). Sent only to apps that send `expectedText` |

## 8. Example session

Ben edits the text of a card while Anna watches.

```mermaid
sequenceDiagram
    participant B as Ben
    participant S as Server
    participant A as Anna

    B->>S: lock.acquire { cardId, EDIT_TEXT }
    S-->>B: lock.granted { expiresInMs: 15000 }
    S-->>A: lock.changed { holders: [Ben] }
    loop every 5 s while editing
        B->>S: lock.renew
    end
    B->>S: mutation { 12, card.setText }
    S-->>B: op { seq 300, mutationId 12 }
    S-->>A: op { seq 300 }
    B->>S: lock.release
    S-->>A: lock.changed { holders: [] }
```
