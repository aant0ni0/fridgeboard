# Architecture

This document explains how Fridgeboard works as a whole: the parts of the system, how a change travels between devices, and how conflicts, disconnects and offline mode are handled. Every rule here comes from a decision in [`decisions.md`](decisions.md), linked in brackets.

> **Status:** design – implementation starts in stage 1. Class and package names are indicative and may change during implementation.

## Contents

1. [Overview](#1-overview)
2. [Modules](#2-modules)
3. [Android app](#3-android-app)
4. [Sync engine](#4-sync-engine)
5. [Server](#5-server)
6. [Data model](#6-data-model)
7. [Life of a change](#7-life-of-a-change)
8. [Locks, presence and deletes](#8-locks-presence-and-deletes)
9. [Reconnect and offline mode](#9-reconnect-and-offline-mode)
10. [Testing strategy](#10-testing-strategy)
11. [Running locally](#11-running-locally)
12. [Known limitations](#12-known-limitations)

---

## 1. Overview

People who live together share one **house**. A house has one **board** – a fridge door – with **cards** of three types: text, drawing and list. Every change is visible on all devices in real time.

```mermaid
flowchart LR
    A["Phone A<br/>Compose · ViewModel<br/>Room: local copy"]
    B["Phone B<br/>Compose · ViewModel<br/>Room: local copy"]
    S["Ktor server<br/>change ordering · locks<br/>presence · broadcast"]
    DB[("PostgreSQL<br/>houses · cards<br/>operation log")]

    A <-- "WebSocket: live changes" --> S
    B <-- "WebSocket: live changes" --> S
    A -. "HTTP: create / join house" .-> S
    B -. "HTTP: create / join house" .-> S
    S --> DB
```

Key principles:

- **The server is the single authority** on the order of changes ([S1](decisions.md#s1)). Clients never resolve conflicts among themselves.
- **Changes are optimistic:** the author sees a change immediately; the server confirms or rejects it ([D2](decisions.md#d2)).
- **HTTP for one-off actions, WebSocket for live changes** ([T7](decisions.md#t7)).
- **No user accounts:** a device proves membership with a token received when it joins ([T10](decisions.md#t10)).

## 2. Modules

The repository is a Gradle monorepo with four modules ([D1](decisions.md#d1)).

```mermaid
flowchart TD
    app["app<br/>Android · Compose · Hilt · Room"]
    sync["sync<br/>sync engine<br/>plain Kotlin"]
    shared["shared<br/>models · protocol · board rules · constants<br/>kotlinx.serialization"]
    server["server<br/>Ktor · Exposed · Flyway"]

    app --> sync
    app --> shared
    sync --> shared
    server --> shared
    server -. "tests only" .-> sync
```

| Module | Responsibility | Knows about |
|---|---|---|
| `shared` | Board model (`Card`, `Stroke`, `ListItem`), operations (`BoardOperation`), board rules (`validate` + reducer, [D23](decisions.md#d23)), protocol messages, shared constants (limits, [timings](decisions.md#d16)) | kotlinx.serialization only |
| `sync` | Keeps confirmed + pending state, applies operations with the reducer from `shared`, talks to a `Transport` interface | `shared` |
| `app` | Screens, gestures, ViewModels, WebSocket client, Room, token storage | `shared`, `sync`, Android |
| `server` | HTTP and WebSocket endpoints, house rooms, locks, presence, database | `shared` |

`sync` has **no Android and no Ktor dependencies**. That is what lets the server's convergence test run the exact same client code as the phone ([D19](decisions.md#d19)).

## 3. Android app

The app follows Google's recommended architecture with unidirectional data flow ([D3](decisions.md#d3)).

```mermaid
flowchart LR
    UI["Compose screen"] -- "calls addCard(), moveCard()…" --> VM["ViewModel"]
    VM -- "submit(op)" --> SE["SyncEngine"]
    SE -- "visible board (StateFlow)" --> VM
    VM -- "UiState (StateFlow)" --> UI
    SE <--> T["WebSocketTransport<br/>Ktor Client + OkHttp"]
    SE <--> R[("Room<br/>confirmed snapshot")]
```

- **Screens** collect a single immutable `UiState` with `collectAsStateWithLifecycle()`. One-off messages (e.g. "The fridge is full") are part of the state and cleared with `messageShown()`.
- **ViewModels** expose plain functions for user actions and turn them into operations for the sync engine.
- **Dependency injection** uses Hilt ([D4](decisions.md#d4)).
- **Rendering:** every card is a composable; the whole board is moved and scaled with one `Modifier.graphicsLayer`; `Canvas` draws strokes inside drawing cards ([D5](decisions.md#d5)).

### Board and gestures

The board has a fixed logical size of **1000 × 1600 units**; cards are **200 × 200** units and positions are stored in board units, so every screen shows the same layout at a different scale ([D7](decisions.md#d7)).

| Gesture | Action |
|---|---|
| One finger on empty space | Pan |
| Two fingers | Zoom and pan |
| Tap a card | Open it in the large edit view |
| Long press + drag a card | Move it (requests a lock) |
| Double tap empty space | Show the whole board |

Details and reasoning: [D6](decisions.md#d6).

### Connection lifecycle

The WebSocket is open only while the app is visible. When `ProcessLifecycleOwner` reports `ON_STOP`, the app waits 5 s and closes the connection; returning earlier cancels the close ([T8](decisions.md#t8), [D16](decisions.md#d16)).

### Local storage

| What | Where | Decision |
|---|---|---|
| Device token | DataStore encrypted with `datastore-tink` (key in Android Keystore), excluded from backups | [D18](decisions.md#d18) |
| Confirmed board | Room: one row per card + one `SyncMeta` row with `lastSeq` | [D21](decisions.md#d21) |
| Pending mutations, drag positions, strokes in progress, presence | Memory only | [T5](decisions.md#t5) |

## 4. Sync engine

The `sync` module is the heart of the client. It keeps **two pieces of state** ([D2](decisions.md#d2)):

1. **Confirmed state** – the board exactly as the server last confirmed it, together with `lastSeq`.
2. **Pending mutations** – changes made on this device that the server has not confirmed yet.

```
visible board = confirmed state + pending mutations applied on top
```

| Event | What the engine does |
|---|---|
| User makes a change | Gives it the next `mutationId`, adds it to pending, sends it, recomputes the visible board |
| Server broadcasts a change (from anyone) | Applies it to the confirmed state, drops own pending mutations with `mutationId ≤` the confirmed one, recomputes |
| Server rejects a change | Removes it from pending, recomputes, shows a message |
| Reconnect | Sends `hello { lastSeq }`, then resends all pending mutations |

Recomputing means applying the pending list to a fresh copy of the confirmed state. Nothing has to be "undone" by hand, and changes from other people never corrupt local edits.

The **reducer** `(BoardState, BoardOperation) → BoardState` is a pure function with a `when` over a `sealed interface BoardOperation`. It lives in `shared` together with `validate`, so the client and the server apply exactly the same rules ([D23](decisions.md#d23)).

**Mutation IDs** are `(clientId, mutationId)` with a per-client counter; **entity IDs** are UUIDs created on the phone ([D10](decisions.md#d10)). **List order** uses fractional-index string keys from a library, sorted by `(sortKey, id)` ([D20](decisions.md#d20)).

## 5. Server

```mermaid
flowchart TD
    subgraph Ktor
        HTTP["HTTP routes<br/>create house · join house"]
        WS["WebSocket route<br/>inside authenticate { }"]
    end
    REG["RoomRegistry<br/>one HouseRoom per active house"]
    ROOM["HouseRoom<br/>Mutex · clients · locks · seq · lastMutationId"]
    REPO["Repositories<br/>Exposed"]
    DB[("PostgreSQL")]

    HTTP --> REPO
    WS --> REG --> ROOM --> REPO --> DB
```

- **Authentication:** every WebSocket and HTTP request carries `Authorization: Bearer <token>`. The server compares a hash of the token with the stored one and rejects invalid tokens before the WebSocket opens ([D17](decisions.md#d17)).
- **`HouseRoom`** holds all live state of one house and processes its changes **one at a time** behind a `Mutex` ([D11](decisions.md#d11)). Every public method takes the lock itself; private helpers never do, because `Mutex` is not reentrant.
- **Outgoing messages** go into a per-connection queue (`Channel`) with its own sending coroutine, so a slow phone never blocks the rest of the house.
- **Dependency injection** is manual: objects are built in `Application.module()` and passed to the route functions ([D15](decisions.md#d15)).
- **Database access** uses Exposed; the schema is managed by **Flyway** SQL migrations that run on start-up ([D14](decisions.md#d14)).

### Processing a mutation

Inside `HouseRoom`, under the lock:

1. **Deduplicate** – `mutationId ≤ lastMutationId` for that client → already applied, skip. A gap is allowed ([D31](decisions.md#d31)).
2. **Validate** – the lock is held where required (checked by `CardLocks`, which `HouseRoom` owns, [D67](decisions.md#d67)), then `validate` from `shared`: the card exists and is not deleted, the card limit is respected, etc. The house's `BoardState` is kept in memory and updated with the same reducer as on the phone ([D23](decisions.md#d23)).
3. **Assign `seq`** – the next number in the house.
4. **Persist** – write the operation to the log and update the affected rows, in one database transaction.
5. **Broadcast** – enqueue the change for every connected client, including the author (this is the author's confirmation).

A rejected mutation is answered with `reject` only to its author. It does not get a `seq`, but it advances `lastMutationId`, so a resend is not processed twice.

When a house is loaded (e.g. after a server restart), its board is read from the `card` table, and its last `seq` and each client's `lastMutationId` are the highest values in the operation log ([D32](decisions.md#d32)).

## 6. Data model

```mermaid
erDiagram
    HOUSE ||--o{ MEMBER : has
    HOUSE ||--o{ BOARD : has
    HOUSE ||--o{ OPERATION : logs
    BOARD ||--o{ CARD : contains
    CARD ||--o{ STROKE : "drawing card"
    CARD ||--o{ LIST_ITEM : "list card"

    HOUSE {
        uuid id PK
        text name
        text invite_code
    }
    MEMBER {
        uuid id PK
        uuid house_id FK
        text display_name
        text token_hash
    }
    BOARD {
        uuid id PK
        uuid house_id FK
        text kind
    }
    CARD {
        uuid id PK
        uuid board_id FK
        text type
        real x
        real y
        bigint z
        text color
        text text
        text title
        boolean deleted
    }
    STROKE {
        uuid id PK
        uuid card_id FK
        jsonb points
        text color
        real width
        boolean deleted
    }
    LIST_ITEM {
        uuid id PK
        uuid card_id FK
        text text
        boolean checked
        text sort_key
        boolean deleted
    }
    OPERATION {
        uuid house_id PK
        bigint seq PK
        uuid client_id
        bigint mutation_id
        uuid member_id FK
        jsonb payload
    }
```

- **One house, one board in the MVP**, but `BOARD` already allows several boards per house (future extension).
- **Strokes and list items have their own tables** – one protocol operation maps to one row operation ([D13](decisions.md#d13)). `STROKE` and `LIST_ITEM` arrive in migration `V2` in stage 4.
- **Deletes are soft** (`deleted = true`) to make a future "Undo" easy ([S4](decisions.md#s4)).
- **`OPERATION`** is the ordered log used for catch-up after a reconnect. `seq` is unique per house.
- `sort_key` uses a byte-wise collation (`COLLATE "C"`) so the database sorts exactly like the app ([D20](decisions.md#d20)).

## 7. Life of a change

Example: Anna adds a card while Ben is connected.

```mermaid
sequenceDiagram
    participant A as Anna's phone
    participant S as Server (HouseRoom)
    participant DB as PostgreSQL
    participant B as Ben's phone

    A->>A: add card optimistically (pending #7)
    A->>S: mutation (clientId, mutationId 7, card.add)
    S->>S: lock Mutex · dedupe · validate · seq = 42
    S->>DB: insert card + log operation 42
    S-->>A: op (seq 42, mutationId 7)
    S-->>B: op (seq 42)
    A->>A: confirm: drop pending #7, lastSeq = 42
    B->>B: apply to confirmed state, lastSeq = 42
```

If the server rejects the change (e.g. the board already has 40 cards), Anna's phone removes pending #7, recomputes the board and shows a message ([D7](decisions.md#d7)).

**Dragging and drawing** also send short-lived updates every 50 ms (`drag`, `stroke.progress`), so others see the movement live. Those updates are only forwarded, never stored; the final position or the finished stroke is sent as a normal mutation ([T9](decisions.md#t9)).

## 8. Locks, presence and deletes

| Card type | Several people at once? | How |
|---|---|---|
| Text | No | Lock while editing ([S2](decisions.md#s2)) |
| Drawing | Yes | Strokes are only added or removed as a whole; the eraser removes whole strokes ([S3](decisions.md#s3)) |
| List | Yes | Each item is independent; checking is last-write-wins; order uses fractional keys ([S5](decisions.md#s5)) |

**Locks** protect text editing and moving a card. A lock lasts **15 s** and the holder renews it **every 5 s**. It is released when editing ends, when the holder disconnects, or when it expires. The server checks the lock again when the change arrives ([D16](decisions.md#d16)).

**Presence** means "has an open WebSocket". The server also tracks which card each person has open, so the app can show who is editing what.

**Deleting a card that someone is editing or drawing on is refused**, and the message says who is using it ([S4](decisions.md#s4)).

## 9. Reconnect and offline mode

**Reconnect** ([S7](decisions.md#s7), [D16](decisions.md#d16)):

1. The connection drops; the app retries after 0.5 → 1 → 2 → 4 → 8 → 10 s (with ±20% jitter).
2. After connecting, the app sends `hello { lastSeq }` and right after it all its pending mutations, in order; duplicates are skipped by `mutationId` ([D10](decisions.md#d10)).
3. The server replies with the missed operations from the log, or with the **full board** if more than 500 changes are missing.

**Offline mode is read-only in the MVP** ([S6](decisions.md#s6)). Without a connection, the app shows the last confirmed board from Room with a "No connection – view only" banner and blocks editing. This removes offline edit conflicts. Offline editing can be added later with a persisted queue of pending mutations.

**Diagnostics panel** – shows the connection state, the last received `seq`, the number of pending mutations and the latency. It helps debugging and demonstrates the behaviour after a connection loss.

## 10. Testing strategy

| Level | What it covers |
|---|---|
| Unit tests | Board reducer, lock rules, fractional ordering, card limit |
| Convergence test – in memory | Real `sync` clients + real `HouseRoom` through an in-memory transport; many randomized rounds with random order and random disconnects; a fixed seed makes every failure reproducible |
| Convergence test – integration | Ktor `testApplication`, real WebSockets, PostgreSQL via Testcontainers with Flyway migrations ([D57](decisions.md#d57)) |
| CI | GitHub Actions builds and runs all tests on every push to any branch ([D8](decisions.md#d8), [D25](decisions.md#d25)) |

The convergence test passes when, after all clients finish and reconnect, **every client's board is identical to the server's** ([D19](decisions.md#d19)).

## 11. Running locally

- **Server and database:** Docker Compose starts Ktor and PostgreSQL ([T6](decisions.md#t6)).
- **Emulator:** reaches the host machine at `10.0.2.2`.
- **Physical devices:** laptop and phones on the same network (e.g. a phone hotspot). Cleartext HTTP is allowed only in debug builds through `network_security_config`.
- **Fallback** if the network isolates devices: Cloudflare Tunnel or ngrok.

Exact commands will be added to the README once the build is set up.

## 12. Known limitations

- **One server instance.** House state lives in the server's memory ([D11](decisions.md#d11)). Running several instances would need coordination through the database or e.g. Redis.
- **No offline editing in the MVP** – read-only mode only ([S6](decisions.md#s6)).
- **No real-time co-editing of the same text** – text cards are locked while edited. Character-level co-editing (CRDT) is a stretch goal.
- **Fixed card size** of 200 × 200 units and **at most 40 cards** per board ([D7](decisions.md#d7)).
- **The operation log is never trimmed** in the MVP.
