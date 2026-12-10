# Decision Log

This document records every significant technical decision made for Fridgeboard: what was decided, why, and which alternatives were rejected. It is the single source of truth for the project's design. If code and this document disagree, one of them must be fixed.

**How to read it**

- **T1–T11** – foundational decisions from the technical discovery (October 2026).
- **S1–S7** – synchronization and conflict rules.
- **D1–D55** – detailed design decisions made before implementation (October–November 2026).
- A decision is never silently changed. If it is revised, the old entry stays and points to the new one (**Amended by** / **Detailed in**).

## Index

| ID | Decision | Status |
|---|---|---|
| [T1](#t1) | Native Android (Kotlin, Jetpack Compose), not Kotlin Multiplatform | Accepted |
| [T2](#t2) | Custom Ktor backend with WebSockets, not a BaaS | Accepted |
| [T3](#t3) | Shared Kotlin module for models and protocol | Detailed in D1 |
| [T4](#t4) | PostgreSQL + Exposed, card content as JSONB | Amended by D13 |
| [T5](#t5) | Room as a local copy of the board | Detailed in D21 |
| [T6](#t6) | Docker Compose locally, demo over a local network | Amended by D75 |
| [T7](#t7) | HTTP for one-off actions, WebSocket for live changes | Accepted |
| [T8](#t8) | WebSocket only while the app is in the foreground | Detailed in D16 |
| [T9](#t9) | Batched drag and drawing updates, only final state persisted | Accepted |
| [T10](#t10) | Device token identity, no user accounts | Detailed in D17, D18 |
| [T11](#t11) | Photos stored outside the database (stretch goal) | Accepted |
| [S1](#s1) | The server is the single authority on ordering | Accepted |
| [S2](#s2) | Locks for text editing and card dragging | Accepted |
| [S3](#s3) | Drawings are made of whole strokes | Accepted |
| [S4](#s4) | A card in use cannot be deleted; deletes are soft | Accepted |
| [S5](#s5) | List items are independent; fractional ordering | Accepted |
| [S6](#s6) | Offline mode is read-only in the MVP | Accepted |
| [S7](#s7) | Reconnect by last known sequence number | Accepted |
| [D1](#d1) | Monorepo with `shared`, `sync`, `app`, `server` modules | Amended by D23 |
| [D2](#d2) | Client state = confirmed state + pending mutations | Accepted |
| [D3](#d3) | UI follows Google's unidirectional data flow guidance | Amended by D23 |
| [D4](#d4) | Hilt in the app, constructor injection elsewhere | Accepted |
| [D5](#d5) | Cards are composables; one `graphicsLayer` for the board | Accepted |
| [D6](#d6) | Free-form zoomable board and its gesture grammar | Accepted |
| [D7](#d7) | Board geometry, card size, z-order and card limit | Accepted |
| [D8](#d8) | Git workflow: trunk-based, PRs, squash merge, CI | Amended by D25 |
| [D9](#d9) | Ktor Client (OkHttp) on Android, Ktor (Netty) on the server | Accepted |
| [D10](#d10) | Mutation IDs per client; UUIDs for entities | Amended by D31 |
| [D11](#d11) | Per-house `Mutex` on the server | Accepted |
| [D12](#d12) | `minSdk 26`, latest stable target and libraries | Accepted |
| [D13](#d13) | Strokes and list items in their own tables | Accepted |
| [D14](#d14) | Database migrations with Flyway and plain SQL | Accepted |
| [D15](#d15) | Manual dependency injection on the server | Accepted |
| [D16](#d16) | Timing parameters | Detailed in D41 |
| [D17](#d17) | WebSocket authentication with a bearer token header | Accepted |
| [D18](#d18) | Token storage with DataStore + `datastore-tink` | Amended by D38 |
| [D19](#d19) | Convergence testing on two levels | Amended by D57 |
| [D20](#d20) | Fractional indexing library | Amended by D53 |
| [D21](#d21) | Room stores one row per card plus sync metadata | Accepted |
| [D22](#d22) | Public GitHub repository | Accepted |
| [D23](#d23) | Board reducer in `shared`, used by the app and the server | Amended by D67 |
| [D24](#d24) | Spotless with ktlint for code formatting | Accepted |
| [D25](#d25) | One branch and one Pull Request per roadmap stage; CI on every push | Amended by D56 |
| [D26](#d26) | Gestures validated on the real board screen, no separate prototype | Accepted |
| [D27](#d27) | Card text is limited to 500 characters | Accepted |
| [D28](#d28) | Naming and package structure | Accepted |
| [D29](#d29) | Card colors: new cards rotate colors; color can be changed | Accepted |
| [D30](#d30) | Limited outgoing queue per connection; a slow phone is disconnected | Accepted |
| [D31](#d31) | A gap in mutation IDs is allowed | Accepted |
| [D32](#d32) | Load a house from the `card` table, not by replaying the log | Accepted |
| [D33](#d33) | Server repositories with Exposed DSL queries, no DAO layer yet | Accepted |
| [D34](#d34) | Security of device tokens, invite codes and house creation | Amended by D35 |
| [D35](#d35) | Request body limit and per-address rate limits, IPv6 risk accepted | Amended by D36, D81 |
| [D36](#d36) | WebSocket message limit, `clientId` not tied to a member | Accepted |
| [D37](#d37) | Server address from `local.properties`, emulator address by default | Accepted |
| [D38](#d38) | Stable `datastore-tink`, keyset excluded from backups, invite code in the join response | Amended by D70 |
| [D39](#d39) | Invite code shown only on request, behind an "Invite" button | Amended by D69 |
| [D40](#d40) | A new `clientId` for every launch of the app | Accepted |
| [D41](#d41) | Reconnect wait shortens only after a stable connection | Accepted |
| [D42](#d42) | Latency = time from sending a change to the server's confirmation | Accepted |
| [D43](#d43) | The server removes expired locks once a second | Amended by D48 |
| [D44](#d44) | The server does not limit how often `drag` is sent | Accepted |
| [D45](#d45) | Who is using a card comes from its lock; no `focus` message | Accepted |
| [D46](#d46) | Text is saved while typing, 0.5 s after the last keystroke | Accepted |
| [D47](#d47) | The "+" button opens a menu to choose the card type | Amended by D68 |
| [D48](#d48) | List and drawing cards take a shared lock | Amended by D52 |
| [D49](#d49) | Exact columns of the stroke and list item tables | Accepted |
| [D50](#d50) | Limits on strokes and list items | Amended by D54 |
| [D51](#d51) | A list item and a list title are sent when editing ends; the later change wins | Accepted |
| [D52](#d52) | A list is opened with the shared `EDIT_LIST` lock, given back after expiry like `DRAW` | Accepted |
| [D53](#d53) | The fractional indexing library lives in `shared`; the board rules refuse wrong sort keys | Accepted |
| [D54](#d54) | A sort key of a list item has at most 100 characters | Accepted |
| [D55](#d55) | List items are reordered by a drag handle with the Reorderable library; the others see the item slide to its place | Accepted |
| [D56](#d56) | A large stage is split into parts, with one branch and one Pull Request per part | Accepted |
| [D57](#d57) | The second level of the convergence test is an integration test; an end-to-end test goes through the app's screens | Accepted |
| [D58](#d58) | Leaving a house revokes the phone's token on the server; the phone forgets its data only after that | Amended by D69 |
| [D59](#d59) | Undo after deleting a card sends `card.restore` with the card's ID; the server restores the card from its database | Accepted |
| [D60](#d60) | Warm, minimal fridge-door UI with unchanged board behavior | Accepted |
| [D61](#d61) | Compact drawing editor, member initials and debug-only connection details | Amended by D84 |
| [D62](#d62) | Shared enamel-door decoration across the board, entry and invitations | Amended by D64 |
| [D63](#d63) | Paper cards pinned with a small red magnet | Accepted |
| [D64](#d64) | Fridge door fills the viewport with equal margins | Accepted |
| [D65](#d65) | Adaptive launcher icon and system splash share the same artwork and green background | Accepted |
| [D66](#d66) | Offline status uses an accessible amber badge | Accepted |
| [D67](#d67) | Lock rules live in `CardLocks`, owned by `HouseRoom` | Accepted |
| [D68](#d68) | Loading indicator only until the phone has a board; saved board shows at once | Accepted |
| [D69](#d69) | "Invite" in the house menu and on the empty fridge | Accepted |
| [D70](#d70) | House name in the create and join responses, saved with the membership; the board screen reads it itself | Accepted |
| [D71](#d71) | The app ignores unknown fields in HTTP answers; the server stays strict | Accepted |
| [D72](#d72) | `hello` carries the protocol version; older apps get `UPDATE_REQUIRED` | Accepted |
| [D73](#d73) | Release build: server address and signing key from environment variables, `https` only, R8 | Amended by D80 |
| [D74](#d74) | Debug build has the application ID suffix `.debug` | Accepted |
| [D75](#d75) | Server on Google Cloud Run, database on Neon's free PostgreSQL | Accepted |
| [D76](#d76) | Server deployed by `deploy.yml` after server changes on `main`, signed in through Workload Identity Federation | Accepted |
| [D77](#d77) | Google Cloud setup in Terraform in `infra/`, taken over with `import` blocks, state in a bucket, run locally | Accepted |
| [D78](#d78) | Uptime alert in Google Cloud Monitoring, dashboard in Grafana Cloud through a read-only service account | Accepted |
| [D79](#d79) | `terraform.yml` checks the format and configuration of `infra/`, without access to the cloud | Accepted |
| [D80](#d80) | Release build has the Cloud Run address by default; the variable only overrides it | Accepted |
| [D81](#d81) | Rate limits count the phone's address from the last `X-Forwarded-For` entry | Accepted |
| [D82](#d82) | Lock answers reach every app window; a card held in one window does not open in another | Accepted |
| [D83](#d83) | A text change carries the text it expects; the server refuses it when the text changed meanwhile | Accepted |
| [D84](#d84) | An About dialog shows the app version; tapping it 7 times opens the connection details, also in release | Accepted |
| [D85](#d85) | Cards and list checkboxes are described for TalkBack; UI Automator tests drive the main paths against the local server | Accepted |
| [D86](#d86) | The app runs in portrait, keeps clear of system bars, puts new cards next to each other and says who uses a card on tap | Accepted |
| [D87](#d87) | A change the database refuses is rejected instead of dropping the connection; other save errors still drop it | Accepted |
| [D88](#d88) | The server container runs as a system user without root rights | Accepted |
| [D89](#d89) | The app is also in Polish and follows the phone's language, which Android 13 and newer let people change per app | Accepted |

---

## Foundational decisions (T)

### T1

**Native Android (Kotlin, Jetpack Compose), not Kotlin Multiplatform.**

- **Why:** The core of the project is real-time synchronization, not multi-platform support. Time is limited. Sync logic lives in plain Kotlin modules, so moving to KMP later only means switching the Gradle plugin.
- **Rejected:** Kotlin Multiplatform – more setup and new tooling with no benefit for the course goals.

### T2

**Custom Ktor backend with WebSockets, not Firebase or Supabase.**

- **Why:** The protocol, locks and change ordering are the heart of the project. A Backend-as-a-Service would hide exactly the parts that should be designed and defended. Firestore also handles frequent writes to a single document poorly.
- **Rejected:** Firebase / Firestore, Supabase Realtime.

### T3

**A shared Kotlin module holds the data models and the protocol, used by both client and server.**

- **Why:** A protocol mismatch between client and server becomes a compile error instead of a runtime bug.
- **Detailed in:** [D1](#d1).

### T4

**PostgreSQL with the Exposed library; card content stored as JSONB.**

- **Why:** Relational data (houses, members, boards) plus flexible per-type content. PostgreSQL runs everywhere, locally and in the cloud.
- **Amended by:** [D13](#d13) – strokes and list items moved to their own tables. PostgreSQL and Exposed stay.

### T5

**Room on the device keeps a copy of the board for a fast start and offline viewing.** Transient data (a card being dragged, a stroke in progress, presence) lives only in memory.

- **Detailed in:** [D21](#d21).

### T6

**Docker Compose (Ktor server + PostgreSQL) for local development. The demo runs on a laptop with 2–3 devices on the same network** (e.g. a phone hotspot).

- **Why:** Cloud hosting is not required for the course.
- **Notes:** The Android emulator reaches the host at `10.0.2.2`. Android blocks cleartext HTTP by default, so a `network_security_config` allows it in debug builds only. University Wi-Fi may isolate clients; fallback: Cloudflare Tunnel or ngrok.
- **Amended by [D75](#d75):** the demo uses the server on Google Cloud. The laptop with a Cloudflare tunnel stays the fallback.

### T7

**HTTP for one-off actions** (create a house, join a house, later: photo upload). **WebSocket for board changes and presence.**

- **Why:** WebSocket fits small, frequent messages in both directions; HTTP fits simple request/response actions.

### T8

**The WebSocket is open only while the app is in the foreground and is closed a few seconds after the app goes to the background** – not immediately.

- **Why:** Saves battery. Closing instantly causes needless reconnects, e.g. when the user only pulls down the notification shade.
- **Detailed in:** [D16](#d16).

### T9

**Card dragging and drawing are sent in batches (about every 50 ms). Only the final state is written to the database.**

- **Why:** Limits network traffic and database writes while staying smooth. For comparison, Liveblocks throttles to 100 ms by default.

### T10

**Identity without accounts:** a device receives a random token when it joins a house. The server stores only a hash of the token and checks it on every connection.

- **Detailed in:** [D17](#d17), [D18](#d18).

### T11

**Photos (stretch goal) are stored outside the database**, behind an `ImageStorage` interface (local disk in development, object storage such as Cloudflare R2 or Google Cloud Storage in the cloud). Uploads go over HTTP; WebSocket messages carry only the image ID.

- **Why:** Binary files do not belong in a relational database.

---

## Synchronization and conflict rules (S)

### S1

**The server is the single authority on ordering** – similar to Figma's multiplayer model. Conflicts are resolved per element, without OT or CRDT.

- Every change gets an ID on the client and is shown immediately (optimistic update).
- The server assigns the next sequence number (`seq`) within the house, stores the change in the operation log and broadcasts it to everyone, including the author as a confirmation.
- A rejected change is rolled back on the client. The ID prevents a resent change from being applied twice.

### S2

**Editing a card's text and dragging a card are protected by a lock** with an expiry time. The lock is renewed while editing and released on finish, on disconnect or on expiry. When a change arrives, the server checks that the lock is still valid.

### S3

**A drawing is made of independent strokes that are only added or removed as a whole.** The eraser removes whole strokes, not pixels. Deleting the same stroke twice is ignored. Concurrent drawing therefore never conflicts.

### S4

**The server knows who has a card open and refuses to delete a card that someone is editing or drawing on**, telling the user who is using it. Deletion is soft (a flag), which makes a future "Undo" easy.

*Amended by [D45](#d45): the server knows who uses a card from its lock, not from a separate `focus` message. A card is in use while another phone holds a valid lock on it, for editing or moving; deleting it is then refused with `LOCKED`, and the app shows the holder's name.*

### S5

**Each list item is edited independently.** Checking an item: last write wins. **Item order uses fractional indexing**: moving an item gives only that item a new sort key between its new neighbours, so two people reordering different items never interfere. If two people move the same item, the last change wins.

### S6

**In the MVP the app works offline in read-only mode**: it shows the last known board and blocks editing, with a "No connection – view only" banner. This removes offline edit conflicts entirely. The architecture leaves room for an offline change queue later.

### S7

**On reconnect, the client sends the number of the last change it knows (`lastSeq`).** The server replies with the missed changes from the log, or with the full state if the gap is large. The same mechanism covers changes sent just before the connection dropped.

---

## Design decisions (D)

### D1

**Monorepo with four Gradle modules:**

| Module | Type | Contents |
|---|---|---|
| `shared` | `kotlin("jvm")` | Data models and protocol messages (kotlinx.serialization) |
| `sync` | `kotlin("jvm")` | Sync engine and board reducer – plain Kotlin, no Android, no Ktor |
| `app` | Android application | Compose UI, ViewModels, Room, networking |
| `server` | Kotlin JVM (Ktor) | HTTP and WebSocket endpoints, house rooms, persistence |

Dependencies: `app → shared, sync`; `server → shared`; `server` tests (`testImplementation`) → `sync`.

- **Why:** One commit can change the protocol, the app and the server together. The convergence test runs the **same `sync` engine as the phone**, so it tests real client code. `shared` and `sync` are plain JVM modules, not KMP; switching later only changes the plugin.
- **Amended by [D23](#d23):** the board reducer moves from `sync` to `shared`, so the server can use it.

### D2

**The client keeps two things: the state confirmed by the server and a list of pending mutations.** The screen shows the confirmed state with the pending mutations applied on top (rebase). A rejected mutation is removed from the list and the view is recomputed.

- **Why:** The Figma / Replicache pattern. No "inverse" operations need to be written, and changes from other people that arrive in the meantime never corrupt the state.
- **Consequences:** The diagnostics panel's "pending" counter is simply the length of the list. On reconnect, all pending mutations are resent (deduplicated by ID, see [D10](#d10)).

### D3

**The UI follows Google's official architecture recommendations (unidirectional data flow):**

- a ViewModel exposes one immutable `UiState` through a `StateFlow`;
- user actions are plain ViewModel functions (`addCard()`, `moveCard()`), not a single `onAction(sealed)` + `when`;
- screens collect state with `collectAsStateWithLifecycle()`;
- one-off messages are part of the state (`message: String?` + `messageShown()`), not a `Channel`;
- no MVI libraries (e.g. Orbit).

The reducer `(state, BoardOperation) → state` with a `sealed interface BoardOperation` and `when` lives in `sync`, where it belongs: operations are serialized, sent over the network and logged.

- **Why:** Matches [developer.android.com/topic/architecture/recommendations](https://developer.android.com/topic/architecture/recommendations). Small composables receive only the lambdas they need (state hoisting).
- **Amended by [D23](#d23):** the reducer lives in `shared`, not in `sync`.

### D4

**Dependency injection: Hilt in `app`; plain constructor injection in `shared` and `sync`.**

- **Why:** Hilt is Google's standard for Android and reports errors at compile time.
- **Rejected:** Koin "because of KMP" – speculative; KMP is not planned.
- **Server:** see [D15](#d15).

### D5

**Rendering: every card is a regular composable. The whole board is panned and zoomed with a single `Modifier.graphicsLayer`. `Canvas` is used only to draw strokes inside drawing cards.**

- **Why:** With a few dozen cards, performance is not a concern, and composables give text, checkboxes, click handling and touch mapping through zoom for free. The board has a fixed size, so the known issue of content disappearing at large layer offsets does not apply.

### D6

**A free-form board with zoom** – cards sit at `x, y` positions like notes on a fridge door, not in a grid.

| Gesture | Action |
|---|---|
| One finger on empty space | Pan the view |
| Tap on a card | Open the card in a large edit view |
| Long press (~0.3–0.4 s, with haptic feedback) and drag | Move the card (a lock is requested from the server) |
| Two fingers | Zoom and pan |
| Double tap on empty space | Zoom out to the whole board |

- **Why:** No accidental moves; the long press is familiar from the Android home screen; addresses the course supervisor's feedback on screen proportions.
- **Validation:** a gesture prototype on a real phone at the start of stage 1.
- **Amended by [D26](#d26):** gestures are validated on the real board screen instead of a separate prototype.

### D7

**Board geometry and limits:**

- the board is **1000 × 1600 units**; positions are `Float` values in board units, clamped to the board;
- cards have a **fixed size of 200 × 200** units (no resizing in the MVP);
- **z-order = the `seq` of the card's last add or move**, so stacking is identical on every device;
- a new card appears in the center of the current view, slightly offset if something is already there; overlapping is allowed;
- **at most 40 cards per board**, enforced by the server (a constant in `shared`; the app may disable "+" earlier). Message: "The fridge is full – remove something".

- **Why:** 40 = 5 × 8 cards without overlap. The limit also gives a natural demo of a **rejected change**: two people add the 40th card at the same time and one of them is rolled back.

### D8

**Git workflow:** GitHub, short-lived branches per task, Pull Requests into `main` (trunk-based), **squash merge**, **Conventional Commits** (e.g. `feat: board pan and zoom`), and **GitHub Actions from day one** (build and tests on every PR).

- **Why:** The history shows progress stage by stage; a green CI and the convergence test running in CI are strong evidence at the project defense.
- **Repository visibility:** see [D22](#d22).
- **Amended by [D25](#d25):** one branch and one Pull Request per stage instead of per task; CI on every push.

### D9

**Networking: Ktor Client with the OkHttp engine for both HTTP and WebSockets** (no Retrofit), with kotlinx.serialization. **Server: Ktor on the Netty engine.**

`sync` does not know about Ktor. It only sees an interface:

```kotlin
interface Transport {
    val incoming: Flow<ServerMessage>
    suspend fun send(message: ClientMessage)
}
```

- **Why:** One family of libraries on both sides, a coroutine-based API, and `testApplication` provides a ready Ktor client in tests.
- **Pitfall:** with OkHttp, the ping interval is set in `OkHttpClient.Builder`, not in Ktor's WebSockets plugin.

### D10

**Mutation IDs follow Replicache: `(clientId, mutationId)`, where `mutationId` is a per-client counter.**

- The server remembers `lastMutationId` for each client. A number ≤ the last one is a duplicate (skipped); a gap is a protocol error.
- **Amended by [D31](#d31):** a gap is allowed.
- A confirmation "processed up to N" removes every pending mutation ≤ N.
- MVP: `clientId` is random on every app start and the counter lives in memory (no offline editing). With offline editing, both will be stored in Room.
- **Entity IDs (cards, strokes, list items) are UUIDs generated on the phone**, because an optimistically added entity must have its ID immediately.

- **Why:** Deduplication needs one number per client instead of a table of all seen IDs, and errors are easy to detect.
- **Consequence:** when a house is loaded on the server (e.g. after a restart), each client's `lastMutationId` is rebuilt from the operation log, so deduplication survives a server restart.

### D11

**Server concurrency: one `Mutex` (kotlinx.coroutines) per house.**

- All state of a house – connected clients, locks, the last `seq`, clients' `lastMutationId` – is private to a `HouseRoom` class.
- Every public method of `HouseRoom` takes the lock itself (`mutex.withLock { … }`). Private helpers do not, because `Mutex` is not reentrant.
- Under the lock: validate → assign `seq` → write to the database → enqueue messages for clients (`trySend`).
- Every WebSocket connection has its own outgoing queue (`Channel`) and its own sending coroutine, so one slow client never blocks the house.

- **Why:** With 2–8 people per house there is no real lock contention. It is the least code and the easiest to reason about.
- **Rejected:** an actor (channel + single consumer coroutine) – more code; the `actor {}` builder is marked `@ObsoleteCoroutinesApi`.
- **Known limitation:** state lives in memory, so the system runs on **one server instance**. Scaling out would need coordination through the database or e.g. Redis.

### D12

**SDK levels and versions:** `minSdk = 26` (Android 8.0); `targetSdk` and `compileSdk` = latest stable (Google Play requires at least API 36 from 31 August 2026); library versions in `gradle/libs.versions.toml`, latest stable at the time the project is created.

- **Why:** API 26 covers about 99% of active devices and provides `java.time` and notification channels without desugaring or `SDK_INT` checks.
- **Rejected:** API 24 (Google's *Now in Android* sample uses it; ~1–2% more devices, not relevant here); API 29+ (excludes devices for no benefit).
- **Revisit if:** a demo device runs Android 7 → lower to 24.

### D13

**Card content is stored in separate tables** (amends [T4](#t4)):

```
card      (id, board_id, type, x, y, z, color, text, title, deleted)
stroke    (id, card_id, points JSONB, color, width, deleted)
list_item (id, card_id, text, checked, sort_key, deleted)
```

- Text is a plain column. List order: `ORDER BY sort_key, id`.
- `stroke` and `list_item` are added in a separate migration in stage 4.

- **Why:** One protocol operation maps to one operation on one row (`INSERT` / `UPDATE`) instead of read–modify–write of a whole JSON document. PostgreSQL rewrites the entire JSONB value on every change, and large values move to TOAST storage, which causes bloat under frequent updates. JSONB stays only for stroke points, which are written once and never changed.
- **Note:** correctness would be guaranteed by [D11](#d11) either way; the gain is performance and simpler code.

*Amended by [D49](#d49): the exact columns, keys and sort order of `stroke` and `list_item`.*

### D14

**Database migrations: Flyway with hand-written SQL files** in `server/src/main/resources/db/migration` (`V1__init.sql`, `V2__strokes_and_list_items.sql`, …), using `flyway-core` and `flyway-database-postgresql`. Migrations run on server start and in tests. Exposed `SchemaUtils` does not create tables. Exposed `MigrationUtils` may be used to suggest SQL, which is then reviewed by hand.

- **Why:** The industry standard; a versioned schema history in Git; the same path for Docker, CI and tests. The project is ready for a cloud deployment with data that must survive schema changes.
- **Considered:** `SchemaUtils.create` – simpler, acceptable without production data, but not a real migration tool.
- **Risk:** SQL and Exposed `Table` objects can drift apart – caught by tests on a real PostgreSQL ([D19](#d19)).

### D15

**Server dependency injection is manual:** constructor injection, with the whole object graph built in one place (`Application.module()`, the composition root) and passed as parameters to `configureHttpRoutes(...)` and `configureWebSocket(...)`. The database is closed via `monitor.subscribe(ApplicationStopped)`. Tests call `module(...)` with fakes.

- **Why:** About 5–7 objects that live as long as the server. None of the problems that make Google recommend Hilt on Android (ViewModel factories, scopes, lifecycles) exist here. No library, everything explicit.
- **Rejected:** Ktor's DI plugin (`ktor-server-di`, new; small gain with two route files); Koin (a second DI library next to Hilt; errors at runtime).
- **Revisit when:** there are about five or more route files with different dependencies → Ktor's DI plugin (constructors stay unchanged).

### D16

**Timing parameters**, kept as constants in one object in `shared` (e.g. `SyncTimings`):

| Parameter | Value |
|---|---|
| Lock lifetime | 15 s |
| Lock renewal | every 5 s |
| Close WebSocket after the app goes to background | 5 s after `ON_STOP` from `ProcessLifecycleOwner` |
| Drag / drawing batches | every 50 ms |
| Text saved while typing | 0.5 s after the last keystroke ([D46](#d46)) |
| WebSocket ping (client) | every 15 s (`OkHttpClient.Builder().pingInterval`) |
| WebSocket ping (server) | `pingPeriod` 15 s, `timeout` 15 s |
| Reconnect backoff | 0.5 → 1 → 2 → 4 → 8 → max 10 s, ±20% random jitter |
| Full state instead of catch-up | more than 500 missed changes |

Presence = an open WebSocket connection; there is no separate heartbeat. The operation log is not trimmed in the MVP.

- **Why:** Renewing at ⅓ of the lifetime tolerates two lost messages. A lock expires (15 s) faster than a dead connection is detected (up to 30 s), so others can edit sooner. The delayed close avoids reconnects when the user glances at notifications ([T8](#t8)). Backoff with jitter does not overload the server after a restart.
- **Revisit:** after testing on real devices in stage 3 – the values are a single file to change.
- **Detailed in [D41](#d41):** when the reconnect wait goes back to 0.5 s.
- **Checked on devices** (23 Nov 2026, a Moto G72 and an Android emulator on the same Wi-Fi as the server). No value needed changing:

| Check | Result |
|---|---|
| Card dragged on one phone (50 ms batches) | Moves on the other phone along the way, with the holder's name |
| Text typed in an open card (saved 0.5 s after the last keystroke, [D46](#d46)) | Shows up on the other phone at every pause in typing |
| Server stops answering, connection stays open | Phone notices after 32 s (ping 15 s + no pong for 15 s) and shows the view-only banner |
| Server restarted | Phone is back online 11 s after the start: about 2 s of server start plus the reconnect wait (at most 10 s) |
| Phone holding a lock loses the network | Others can use the card again after 17 s (15 s lock lifetime plus the 1 s expiry check) |
| Cold start until the saved board is shown | About 4 s on the phone, about 16 s on the emulator; both include 1–2 s of the measuring tool |

### D17

**WebSocket authentication: the device token is sent in the `Authorization: Bearer <token>` header when the connection is opened** (the handshake). The server uses `ktor-server-auth` with the `bearer` provider and places the `webSocket(...)` route inside `authenticate { }`, so an invalid token is rejected before the connection opens. The first message, `hello { lastSeq }`, carries **no token** – only sync information. HTTP requests use the same header.

- **Why:** The standard approach, built into Ktor; strangers never get an open connection. OkHttp sets headers on the WebSocket handshake without problems – the browser limitation does not apply to a native app.
- **Rejected:** the token in the `hello` message (more custom security code); the token in the URL (leaks into server logs).

### D18

**The token is stored on the device with DataStore and the official `androidx.datastore:datastore-tink` add-on (`AeadSerializer`).** The Tink key is protected by the Android Keystore; `associatedData` is the unique file name; the alpha version is pinned. The token is excluded from backups (`dataExtractionRules` / `fullBackupContent`). A decryption failure (`CorruptionException`, e.g. a lost key) means "not a member of any house" and the user enters the invite code again.

- **Why:** The official successor of the deprecated `EncryptedSharedPreferences` (deprecated in 1.1.0). Real encryption with very little code; credentials are never stored as plain text.
- **Risk:** alpha API – small, because it is one class used in one place.
- **Fallback:** DataStore + Tink wired by hand (the same library).
- **Rejected:** plain DataStore (the token in plain text).
- **Amended by [D38](#d38):** `datastore-tink` is stable since DataStore 1.3.0; the Tink keyset is excluded from backups too.

### D19

**The convergence test runs on two levels:**

1. **In memory** – the real `sync` engine (clients) talks to the real `HouseRoom` through an in-memory transport, with an in-memory repository. Many randomized rounds with a fixed seed. Written in stage 2.
2. **End to end** – Ktor `testApplication`, real WebSockets and PostgreSQL via **Testcontainers** with the Flyway migrations. One or two scenarios. Written in stage 5.

Server repositories sit behind interfaces (e.g. `OperationRepository`) with a PostgreSQL and an in-memory implementation. CI runs the Testcontainers job on `ubuntu-latest`.

- **Why:** The test pyramid. The fast level catches rare logic bugs across thousands of deterministic scenarios; the full level confirms that the network, JSON and the database fit together. Running everything "with the server in one process" matches the technical discovery.
- **Rejected:** H2 as a test database – it cannot run our PostgreSQL SQL (JSONB, PostgreSQL-specific migrations).
- **Amended by [D57](#d57):** the second level is called an integration test, because it has no app screens.

### D20

**Fractional indexing uses the library `com.davidarvelo:fractional-indexing`** – the Kotlin port of Rocicorp's `fractional-indexing`, with base-62 string keys and `generateKeyBetween`. It is used in `sync`, so keys are generated on the phone during the optimistic update.

- Ties (two people insert at the same place and get the same key) are broken by sorting on `(sort_key, id)`.
- Keys are compared as plain strings, never with locale-aware comparison. In PostgreSQL, the column uses `COLLATE "C"`.
- Our own unit tests cover how we use the library.

- **Why:** The port is recommended by the original authors and is byte-for-byte compatible with the reference implementation; plain Kotlin with no dependencies.
- **Rejected:** a custom implementation (100–150 lines of edge cases); `Double` keys (run out of precision after about 50 inserts at the same place).

*Amended by [D53](#d53): the library is used in `shared`, so the server checks sort keys with it too.*

### D21

**Room stores one row per card plus one row of sync metadata.**

- `CardSnapshot(cardId, json)` – the whole card including strokes and list items, serialized with kotlinx.serialization using the same models as `sync`.
- `SyncMeta(lastSeq, …)`.
- Only **server-confirmed** state is stored. Changed cards and `lastSeq` are written in **one transaction**, about 1 s after the last change (debounced).
- On start: read Room → load the confirmed state into `sync` → send `hello { lastSeq }`. The screen reads from the in-memory state ([D2](#d2)), not from Room.

- **Why:** The pattern used by real-time sync apps – Linear stores one record per object plus a `_meta` store with `lastSyncId` and writes only confirmed changes; Replicache stores key → JSON. Little code and no second copy of the "apply a change" logic.
- **Rejected:** fully normalized tables with columns (much more code, duplicated logic); a single snapshot of the whole board (Android cannot read a row larger than roughly 2–4 MB, and every change would rewrite everything).
- **Future:** offline editing will add a table of pending mutations.

### D22

**The GitHub repository is public from day one:** `fridgeboard`.

- **Why:** A portfolio project from the start; unlimited GitHub Actions minutes for public repositories.
- **Accepted risk:** the work is visible while in progress.

### D23

**The board rules live in `shared`, and both the app and the server use them.** Amends [D1](#d1) and [D3](#d3).

- `shared` contains, next to the models, a `validate(state, op)` function that returns a reject reason (`CARD_LIMIT`, `NOT_FOUND`, `INVALID`) or nothing, and the reducer `(BoardState, BoardOperation) → BoardState` (limits, clamping, z-order). Both are pure Kotlin with no new dependencies.
- `sync` keeps only the sync engine: confirmed state, pending mutations, `Transport`.
- `HouseRoom` keeps the house's `BoardState` in memory (loaded from the database together with the last `seq`), runs `validate` and then the reducer for every mutation. Lock checks stay in `HouseRoom`, because locks are not part of the board.
- Dependencies are unchanged: `server → shared`; `server` tests → `sync`.

- **Why:** The phone shows a change before the server confirms it ([S1](#s1)), and the server decides whether the change is allowed. If both apply the same code, the optimistic view always matches the server's result – no card "jumps" after confirmation. Replicache uses the same pattern: the same mutation code runs on the client and the server. With D1 as written, the server could not see the reducer at all.
- **Rejected:** the server depending on `sync` (it would pull in the client engine it does not need); separate validation code on the server (the same rules written twice, which can drift apart and cause exactly the divergence the project must avoid).
- **Amended by [D67](#d67):** the lock checks move from `HouseRoom` into `CardLocks`, which `HouseRoom` owns.

### D24

**Code formatting is checked and fixed by Spotless, which runs ktlint** (Android Studio code style, rules in `.editorconfig`).

- `./gradlew spotlessApply` formats the code locally; `./gradlew spotlessCheck` runs in CI and fails the build on violations.
- The ktlint version is pinned in `gradle/libs.versions.toml`, so local and CI results are identical.
- Set up together with the Gradle skeleton and CI (roadmap 0.1 and 0.2).

- **Why:** One command for all modules, one source of rules (`.editorconfig`), widely used in Android projects.
- **Rejected:** the `ktlint-gradle` plugin (Kotlin only, less actively developed than Spotless); IDE formatting only (CI would not catch violations).

### D25

**One branch and one Pull Request per roadmap stage; CI on every push.** Amends [D8](#d8).

- A stage gets one branch (e.g. `feat/local-board`). **Each roadmap step is one commit** on it (Conventional Commits).
- CI runs on **every push to any branch**, so every step is built and tested as soon as it is pushed. A Pull Request shows the result of its latest commit; a separate `pull_request` trigger would only run the same build twice.
- The Pull Request is opened when the stage is done and merged with **Rebase and merge**, so every step stays a separate commit on `main`. Squash merge would turn a whole stage into one commit.
- Each step is reviewed when it is pushed, not only once at the end of the stage.

- **Why:** One developer – a Pull Request per step is overhead without a reviewer to wait for. A stage is one feature, so one Pull Request per stage is easy to describe; step commits keep the detailed history.
- **Accepted trade-off:** a stage's Pull Request is large, so it is reviewed step by step.
- **Amended by [D56](#d56):** a large stage is split into parts, each with its own branch and Pull Request.
- **Rejected:** a Pull Request per step (overhead); squash merge per stage (loses the step history).

### D26

**Gestures are validated on the real board screen, not in a separate prototype.** Amends [D6](#d6).

- The board screen is built with hard-coded cards first and tested on a real phone straight away; the same code is kept and later connected to real data.

- **Why:** a prototype would be almost the same code as the real screen, written to be thrown away.
- **Accepted risk:** gesture problems show up a few days later, still within stage 1.

### D27

**Card text is limited to 500 characters.** Extends [D7](#d7).

- `MAX_TEXT_LENGTH = 500` is a constant in `shared`, next to `MAX_CARDS`. `validate` rejects a longer `card.setText` with `INVALID`; the app limits the text field to the same length.

- **Why:** the server must not trust the client. Without a limit, one modified client could store a huge text that is saved in the database, kept in the operation log and sent to every phone. A card is 200 × 200 units, so 500 characters is already more than fits on it.

### D28

**Naming and package structure follow Google's architecture guides; packages are grouped by feature, then by layer.**

| What | Pattern | Example |
|---|---|---|
| Repository – the only entry point to a type of data | *data* + `Repository` | `BoardRepository` |
| Data source – one source of data | *data* + `Local` / `Remote` + `DataSource` | `HouseLocalDataSource` |
| Screen-level state holder | *feature* + `ViewModel` | `BoardViewModel` |
| Screen UI state | *feature* + `UiState` | `BoardUiState` |
| Screen composable that takes the ViewModel | *feature* + `Screen` | `BoardScreen` |
| Live state of one active house on the server (one instance per house) | *thing* + `Room` | `HouseRoom` |
| Server object that hands out the room for a house | *thing* + `Registry` | `HouseRoomRegistry` |
| One of several implementations of a repository – named by where it keeps the data | *storage* + *data* + `Repository` | `PostgresBoardRepository` |
| Test double that replaces a real implementation in tests | `Fake` + *name* | `FakeBoardRepository` |
| Test class | *class* + `Test`, test names are sentences in backticks | `BoardRulesTest` |

- **Amended in step 2.4:** added the rows for repository implementations and test fakes, following the [testing guide](https://developer.android.com/training/testing/fundamentals/test-doubles), which prefers fakes over mocks.
- `Service` is not added to names: the package already says the layer, and the suffix suggests one shared object, while `HouseRoom` exists once per active house.
- Names use full words, never abbreviations (`BoardOperation`, not `Op`). No `Impl` suffix: an interface is added only when there is a second implementation or a test fake needs it.
- A repository may hold its single data source itself; it is split when a second source appears (allowed by the data layer guide).
- Server layers: `routes` only translate HTTP and WebSocket requests into calls; `service` holds the rules and live state (e.g. `HouseRoom` with its `Mutex`) and knows nothing about HTTP or the database, so the convergence test ([D19](#d19)) runs it without a network; `data` holds repositories. Subpackages are created only when their first file appears.

| Module | Packages |
|---|---|
| `app` | `com.fridgeboard.<feature>.ui`, `com.fridgeboard.<feature>.data`; `com.fridgeboard.di` when Hilt modules appear |
| `shared` | `com.fridgeboard.shared.<area>` – e.g. `board`, later `protocol` |
| `sync` | `com.fridgeboard.sync` |
| `server` | `com.fridgeboard.server.<feature>.routes`, `.service`, `.data`; `com.fridgeboard.server.database` for the connection and Exposed tables. The features themselves are chosen in stage 2 |

- **Why:** the naming patterns come from Google's [data layer](https://developer.android.com/topic/architecture/data-layer#naming-conventions) and [state holder](https://developer.android.com/topic/architecture/ui-layer/stateholders) guides, so every class name says its role. Google does not prescribe packages; grouping by feature keeps files that change together in one place, while the `ui` / `data` split keeps the layers from [D3](#d3) visible. The ViewModel depends on `BoardRepository`, so replacing the local board with the sync engine in step 2.7b happens inside the repository and the ViewModel does not change.
- **Server:** the [Ktor documentation](https://ktor.io/docs/server-application-structure.html) recommends grouping by feature for medium-sized projects; `routes` / `service` / `data` is the most common layer naming in Kotlin and Java backends.
- **Rejected:** packages by layer at the top (`ui/`, `data/`) – files of one feature end up scattered; flat feature packages – layers mixed in one folder.

### D29

**Card colors: a new card gets the next color in turn, and the color can be changed in the card's edit view.** Extends [D7](#d7).

- Colors: `YELLOW`, `PINK`, `BLUE`, `GREEN`. The color of a new card follows the number of cards on the board, so cards added one after another differ without any extra state.
- New operation `card.setColor { cardId, color }`. It needs no lock: changing a color is a single value, so if two people change it at the same time, the last change wins (like checking a list item, [S5](#s5)).

- **Why:** cards in one color look like one blob; choosing a color is a basic expectation of sticky notes and costs one operation, handled like `card.setText`.
- **Rejected:** colors only at creation (no way to fix a color); a free color picker (more UI, colors that clash with the text).

### D30

**Every connection has an outgoing queue with a limit. When a phone's queue is full, the server disconnects that phone.** Details [D11](#d11).

- `HouseRoom` puts messages into each phone's queue without waiting (`trySend`). If the queue is full, the room closes it and forgets the connection; the rest of the house is not affected.
- The phone reconnects and catches up with `hello { lastSeq }` → `sync` or `snapshot` ([S7](#s7)). Nothing is lost, because every accepted change is already in the database.

- **Why:** a phone on a very slow network would otherwise make its queue grow without end and use up the server's memory. Bounded queues with disconnection of slow consumers are the standard way to protect a real-time server.
- **Rejected:** an unlimited queue (memory risk); waiting for a slow phone (blocks the whole house).

### D31

**A gap in a client's mutation IDs is allowed: any ID higher than the last one is a new mutation.** Amends [D10](#d10).

- Duplicates are still skipped (ID ≤ the last one).
- **Why:** rejected mutations are not written to the operation log, so after a server restart the remembered last ID can be lower than the ID of a rejected mutation. With gaps treated as errors, the phone's next mutation would be refused again and again. A phone sends its mutations in order over one connection, so a gap only means mutations that were rejected or lost – never a wrong order.
- **Rejected:** storing every client's last ID in a separate table (more storage and code for the same result); writing rejected mutations to the log.

### D32

**When a house is loaded, its board is read from the `card` table; the operation log is not replayed.** Every accepted change is written to the log and to `card` in one transaction.

- The last `seq` and each client's `lastMutationId` are still the highest values in the log ([D10](#d10)).
- The log is needed only for catch-up after a reconnect ([S7](#s7)) and for these two numbers.
- **Why:** loading a house does not get slower as its history grows, and the current board can be read with plain SQL.
- **Rejected:** replaying the whole log on every load (less code, but slower the longer a house is used).
- **Future:** deleting old log entries will need each client's `lastMutationId` stored outside the log.

### D33

**Server repositories use the Exposed DSL and contain their own queries; there is no separate DAO layer for now.**

- The repository interface (e.g. `BoardRepository`) stays high-level: `HouseRoom` sees "load the board" and "save a change", never SQL.
- The implementation (e.g. `PostgresBoardRepository`) holds the queries, split into small named private functions (`insertOperation`, `upsertCard`, …). It also owns the transaction.
- **Why:** with two changing tables, a DAO per table would add classes with two or three functions each. The DSL shows the real SQL, and the models stay the ones from `shared`.
- **Rejected:** the Exposed DAO API (a second entity class for every model, plus copying fields between them); a DAO per table under the repository right now.
- **Revisit in stage 4:** when `stroke` and `list_item` arrive, split the queries into one DAO per table and keep the transaction in the repository.

### D34

**Houses, device tokens and invite codes are protected with random secrets, hashing, rate limits and input checks.** Details [T10](#t10), [D17](#d17).

- **Device token:** 32 random bytes from `SecureRandom`, sent to the app as Base64url text. The database stores only its SHA-256 hash, with a unique index. The token is returned once, never logged, and sent only in the `Authorization: Bearer` header ([D17](#d17)). It has no refresh token and does not expire: the server checks it in the database, so it can be revoked at any time.
- **Invite code:** 8 characters from an alphabet without look-alike characters (no `0`/`O`, `1`/`I`/`L`), drawn with `SecureRandom`. An entered code is upper-cased and stripped of spaces and dashes. A collision with an existing code (`UNIQUE`) means drawing again. The code does not expire.
- **Rate limits** (Ktor `RateLimit` plugin, per IP address): joining a house 5 times per minute, creating a house 10 times per hour. Over the limit the server answers `429 TOO_MANY_REQUESTS`.
- **Input:** the house name and the display name are trimmed, 1–40 characters long and must not contain `\u0000`; otherwise `400 INVALID_REQUEST`. A wrong invite code always gets the same `404`.
- **Production** runs only over HTTPS.
- **Why:** [RFC 6750](https://datatracker.ietf.org/doc/html/rfc6750) puts bearer tokens in the header because URLs leak into logs and histories. A random 256-bit token cannot be guessed, so a fast hash is enough; slow hashes such as bcrypt are meant for passwords chosen by people. The rate limit makes guessing an 8-character code pointless ([Ktor rate limiting](https://ktor.io/docs/server-rate-limit.html)).
- **Rejected:** JWT with refresh tokens (one server issues and checks the tokens, and a token must be revocable at once); invite codes that expire or work only once (inconvenient for a household, and the rate limit already stops guessing); bcrypt for tokens (slower with no gain for random tokens).
- **Amended by [D35](#d35):** request body size limit, client address behind a proxy, accepted IPv6 risk.
- **Later (stretch goal):** changing the invite code and removing a member.

### D35

**Every request body is limited to 16 KB, and rate limits count attempts per client IP address.** Amends [D34](#d34).

- A larger body is refused with `413 REQUEST_TOO_LARGE` (Ktor `RequestBodyLimit`), so one huge request cannot fill the server memory.
- Behind a reverse proxy the server must read the client address from the `Forwarded` headers (Ktor `ForwardedHeaders`); otherwise every client shares the proxy's limit.
- **Accepted risk:** an IPv6 home connection gets a whole `/64` block of addresses, so an attacker can switch addresses and get around the per-address limit. For a household board this risk is accepted, because the fix (counting per `/64` block) adds address parsing for a small gain.
- **Rejected:** counting IPv6 attempts per `/64` block (more code that is easy to get wrong).
- **Amended by [D36](#d36):** the 16 KB limit covers only HTTP request bodies; WebSocket messages get their own limit of the same size.
- **Amended by [D81](#d81):** the client address comes from the last `X-Forwarded-For` entry (Ktor `XForwardedHeaders`), the one Cloud Run adds.

### D36

**A WebSocket message is limited to 16 KB, the same as an HTTP request body, and a `clientId` is not tied to a member.** Amends [D35](#d35).

- `RequestBodyLimit` applies only to the HTTP routes under `/api`; installed for the whole server it would also block the WebSocket upgrade. WebSocket messages are limited with `maxFrameSize`, and a larger message closes the connection with code `1009` (too big).
- **Accepted risk:** a member who knows another phone's `clientId` (it is part of every `op` message) can send `hello` with it and push that phone off the board. Any member can already delete every card, because the invite code gives full access ([D34](#d34)), so this adds no new harm in a household.
- **Rejected:** tying a `clientId` to the member who first used it (a new column in the operation log and a protocol change for no real gain today).
- **Revisit when:** members get different rights (for example read-only); then stop sending another phone's `clientId` in `op`.

### D37

**The app reads the server address from `fridgeboard.serverUrl` in `local.properties` and builds it into `BuildConfig.SERVER_URL`; without the entry it uses `http://10.0.2.2:8080`, the address of the computer as seen from the emulator.**

- `local.properties` stays out of git, so every developer and every network can have its own address without changing the code. After a change of the address the app is built again.
- Cleartext HTTP is allowed only in the debug build (`src/debug` network security config); a release build needs an HTTPS address.
- **Why:** the standard Android place for machine-specific settings (the SDK path already lives there); no extra screen or stored state.
- **Rejected:** an address field in the app (an extra screen, validation and storage for a development need); a fixed emulator address (a code change before every test on a real phone).

### D38

**The membership (`houseId`, `memberId`, `inviteCode`, `token`) is stored with the stable DataStore 1.3.0 and `datastore-tink`; the join response also returns the invite code.** Amends [D18](#d18).

- `datastore-tink` left alpha in DataStore 1.3.0 (October 2026), so the risk of an alpha API from D18 is gone.
- Both the encrypted DataStore file and the Tink keyset (`SharedPreferences`) are excluded from cloud backup and device transfer. A keyset restored without its Android Keystore master key could not be used anyway.
- A file that cannot be decrypted or read is replaced with "no membership" (`ReplaceFileCorruptionHandler`), so the user simply joins again.
- If the Tink keyset cannot be loaded at start (the Android Keystore lost or broke its master key, which happens on some devices), the app deletes the master key, the keyset and the membership file and creates a new key. Without this the app would crash at every start; with it the user joins the house again, as [D18](#d18) promises.
- `POST /api/houses/join` returns `inviteCode` (cleaned), so every member can show the code and invite others, not only the person who created the house.
- **Why:** one source for the code on every phone; the server already knows the cleaned code, so the app does not repeat the cleaning rules.
- **Rejected:** keeping the code only on the creator's phone (other members could not invite anyone).
- **Amended by [D70](#d70):** the membership also stores the house name, which the create and join responses return.

### D39

**The invite code is shown only on request: the board has an "Invite" button that opens a dialog with the code.**

- The code never expires and gives full access to the house ([D34](#d34)), so it is not printed on the board all the time, where it would end up in screenshots or be seen by guests.
- The first screen offers "Join" (the default tab, because most members join) and "Create"; after success the app switches to the board by itself, because it watches the saved membership.
- **Why:** the same pattern as group invite links in messaging apps, behind one tap; one button and one dialog.
- **Rejected:** a label with the code always visible on the board (easy to leak); a "copy" button (can be added later, not needed to invite someone in person).
- **Amended by [D69](#d69):** "Invite" moves from a button in the header into the house menu, and also shows on the empty fridge.

### D40

**The app draws a new random `clientId` every time it starts; it is a session identifier, not a device identifier.** Details [D10](#d10).

- The `mutationId` counter and the pending changes live only in memory, so they start from zero after every launch. A new `clientId` keeps the server's duplicate check (`lastMutationId` per `clientId`) correct.
- Who the user is comes from the token (`memberId`); the `clientId` only numbers the changes of one launch.
- **Why:** the same model as Replicache (a new client on every app load, mutation IDs counted per client) and Yjs (a fresh client ID for every session).
- **Rejected:** a `clientId` stored forever in DataStore. After a restart the counter would start again at 1, and the server would treat every new change as a duplicate and drop it without a word.
- **Revisit when:** pending changes are stored on the phone (stretch goal 4); then the `clientId` and the counter are stored together.

### D41

**The wait before a reconnect goes back to 0.5 s only after a connection that lasted at least 10 s (`STABLE_CONNECTION_TIME`).** Details [D16](#d16).

- A connection that opens and closes at once (the server answers `error` and closes, or is overloaded) does not count as a success, so the waits keep growing up to 10 s instead of repeating every 0.5 s.
- The 10 s limit is applied after the random part, so no wait is ever longer than 10 s.
- When the app comes back to the foreground, the waiting starts from 0.5 s again.
- **Why:** a phone must not hammer a server that keeps closing its connections (battery, network, server log).
- **Rejected:** resetting the wait at every successful handshake (a server that closes at once would be tried twice a second, without end).

### D42

**The latency in the diagnostics panel is the time from sending one of our changes to the server's `accepted` for it.**

- The `SyncEngine` notes when each change is sent (also when it is sent again after a reconnect) and measures the time when its `accepted` arrives. The panel shows the last measurement, or `—` before the first one.
- Changes confirmed by `sync` or `snapshot` after a reconnect are not measured, because their `accepted` was lost with the old connection.
- **Why:** it uses messages the protocol already has, so the server does not change, and it measures what the user feels: how long a change waits for confirmation.
- **Rejected:** a separate `ping` / `pong` message every few seconds. It would update all the time, but it needs new protocol messages and server code only for a debugging panel. The WebSocket ping of OkHttp does not report its round-trip time.
- **Revisit when:** the panel should show the latency while nobody edits the board.

### D43

**The server looks for expired locks once a second, removes them and tells everyone with `lock.changed { null }`.** Details [S2](#s2) and [D16](#d16). Amended by [D48](#d48): `lock.changed` now carries a list of holders, empty when the card is free, and a phone that renews an expired drawing lock gets it back when nobody is moving the card.

- The phone renews its lock every 5 s and releases it with `lock.release` when it finishes. Expiry is only a safety net for a phone that stops answering (no network, app killed). The check reads the server's own list of locks and sends nothing unless a lock has expired.
- A lock past its time no longer counts even before the check runs: a change that needs it is rejected with `LOCKED`, and another phone can take the card.
- A lock belongs to one connection and is released when that phone disconnects.
- **Why:** the lease pattern used by etcd (the client renews, the server removes leases past their time). With a few cards per house, checking all locks once a second costs nothing.
- **Rejected:** a separate timer for every lock, restarted on every renewal. It is exact to the millisecond, but every renewal, release and disconnect must cancel its timer: more code for a gain of under 1 s.

### D44

**The server forwards every `drag` from the phone holding the card's move lock, without limiting how often it arrives.** The app itself sends at most one `drag` every 50 ms ([T9](#t9)).

- `drag` is accepted only from a house member whose phone holds a valid `MOVE` lock on that card, so a stranger cannot send it, and only one phone per card at a time.
- `drag` is never saved, so too many of them cost only network traffic, not the database.
- **Why:** the members of one house are trusted people, and the outbox of each connection is limited: a phone that cannot keep up is disconnected instead of filling the memory.
- **Rejected:** a per-connection limit on the server that drops `drag` sent sooner than 50 ms after the previous one. It protects against a broken or modified app, but adds timing state per connection for a risk that this project does not have.
- **Revisit when:** the server is opened to people who do not know each other, or `drag` traffic shows up as a problem.

### D45

**Who is using a card comes from its lock. There is no `focus` message.** Amends [S4](#s4).

- Opening a card for editing and moving it already take a lock ([S2](#s2)), and `lock.changed` tells everyone who holds it. The app draws a border with that person's name and ignores touches on the card.
- `presence` lists only who is online. `snapshot` and `sync` carry both the people online and the locks held, so a phone that connects sees at once which cards are taken.
- Presence and locks live only in memory, on the server and in the app. After a lost connection the app forgets them until the next `snapshot` / `sync`.
- A card held by the same member on another phone gets no border, because the border is drawn only for other members. Tapping it shows that member's own name. Accepted, because each person normally uses one phone.
- **Why:** the lock already says who uses a card, with expiry and release on disconnect. A second message for the same thing would need its own cleanup and could disagree with the lock.
- **Rejected:** `focus { cardId }` sent when a card is opened, as first planned. It shows a card as open even before the lock is granted, but it duplicates the lock.
- **Revisit when:** a card can be open without a lock, for example to only look at a drawing.

*Amended by [D48](#d48): list and drawing cards take a shared lock that several phones may hold at once.*

### D46

**While a card is open, its text is saved with a normal `card.setText` 0.5 s after the last keystroke**, so the others see the text as it is written. Closing the card saves whatever is still unsaved.

- The writer holds the `EDIT_TEXT` lock the whole time ([S2](#s2)), so nobody else can change the text meanwhile and no two versions can mix.
- The text field on the writer's phone keeps its own state, so the changes coming back from the server do not move the cursor.
- **Why:** it reuses the change that already exists: the lock, the server's checks and the broadcast. A text that is written but not closed is not lost if the app is killed.
- **Rejected:** a transient preview message like `drag` ([T9](#t9)), with only the final text saved. It writes less to the database, but needs a new message on the server, in the engine and on the screen, and loses the text if the app is killed. With at most 500 characters per card, the extra saves cost nothing.
- **Revisit when:** the operation log grows too fast because of typing.

### D47

**Tapping "+" opens a small menu with the three card types: Text, List and Drawing.** Tapping a type adds that card in the middle of the visible board, as today. The "+" turns into "×"; tapping it or pressing Back closes the menu.

- Follows the Material 3 FAB menu (`FloatingActionButtonMenu`), built from stable parts: a `FloatingActionButton` whose "+" turns into "×", and tonal buttons with an icon and a label that unfold above it. `FloatingActionButtonMenu` is experimental and is not part of the stable Material 3 1.4 that the app uses; the menu is switched to it once it is in a stable release.
- Icons are Material Symbols vector drawables from Google's `material-design-icons` repository, because the `material-icons` libraries get no new icons after Compose 1.7, do not have the Material Symbols style, and the small one lacks the text and checklist icons.
- List and Drawing are shown greyed out with "Soon" until their editors exist (steps 4.2 and 4.4), so no card that cannot be edited is ever added.
- The type of a card is visible from its content (text, checkboxes, strokes), as in Google Keep.
- **Why:** it is the pattern from the Android developer documentation, and Google Keep moved to it in late 2024 (reported by 9to5Google and Android Authority). With three types the board stays clear and the choice is one tap away.
- **Amended by [D68](#d68):** the app now uses Material 3 1.5.0. `FloatingActionButtonMenu` is still experimental there, so the menu stays built from stable parts.
- **Rejected:** three separate buttons at the bottom (one tap less, but they cover the board, and Google Keep dropped them); always creating a text card and changing its type later (the contents of the types do not convert into each other).
- **Revisit when:** there are more card types than fit in the menu.

### D48

**List and drawing cards take a shared lock: several phones may hold it at the same time.** Text cards keep the exclusive lock from [S2](#s2). Amends [D45](#d45).

- A shared lock works like the exclusive one: renewed every 5 s, expires after 15 s, released when the card is closed or the phone disconnects ([D16](#d16)). The server keeps the list of its holders.
- A list or drawing someone is in gets a light border with the holders' names, without a padlock, and can still be opened by others, who see their changes live. A text card in use keeps the full border and cannot be opened.
- A card with any valid lock of another phone, shared or exclusive, cannot be deleted ([S4](#s4)).
- A shared lock is shared only with locks of the same purpose. While anyone draws, nobody else can move the card, and while someone moves it, nobody can start drawing. A drawing is opened with the `DRAW` purpose, and the server grants `DRAW` only on drawings.
- Phones see who holds a card, not why. A drawing someone is moving also gets the light border, and a tap on it is refused with their name. This is rare and harmless, so the protocol does not carry the purpose.
- `lock.renew` carries the purpose too. A phone whose drawing lock expired, for example during a short pause in the network, gets it back when it renews, unless someone is moving the card. Without this a person would be thrown out of a drawing the others still share, with a message that someone is using the card. Strokes never overwrite each other, so nothing is lost. An expired text or move lock is still refused, because someone may have changed the text meanwhile and the old one would overwrite it. Expiry still frees the card of a phone that is gone.
- **Why:** list items and strokes never conflict ([S5](#s5), [S3](#s3)), so several people may edit at once, but the app still needs to know who is in the card for the border and for S4. The lock machinery already handles renewal, expiry and disconnects, so no new kind of message is needed. The existing ones change: `lock.changed` and the `locks` in `snapshot` / `sync` carry a list of holders (`holderMemberIds`) instead of one.
- **Rejected:** bringing back `focus` (a second mechanism for the same thing, with its own cleanup, that could disagree with the locks).
- **Revisit when:** text cards get real-time co-editing (stretch goal: CRDT), after which a text card could also take a shared lock.

*Amended by [D52](#d52): a list is opened with its own shared purpose, `EDIT_LIST`, and an expired list lock is given back like a drawing lock.*

### D49

**The exact shape of the stroke and list item tables** (amends [D13](#d13)). Added by migration `V3__strokes_and_list_items.sql`, because `V2` already creates `member`.

| Table | Column | Type | Notes |
|---|---|---|---|
| `card` | `title` | `TEXT NOT NULL DEFAULT ''` | new: the title of a list card |
| `stroke` | `board_id`, `id` | `UUID NOT NULL` | primary key |
| | `card_id` | `UUID NOT NULL` | `(board_id, card_id)` → `card (board_id, id)` |
| | `points` | `JSONB NOT NULL` | the points `x, y` of the stroke, written once |
| | `color` | `TEXT NOT NULL` | |
| | `width` | `REAL NOT NULL` | |
| | `z` | `BIGINT NOT NULL` | drawing order: the sequence number of the change that added it |
| | `deleted` | `BOOLEAN NOT NULL DEFAULT FALSE` | the eraser removes whole strokes ([S3](#s3)) |
| `list_item` | `board_id`, `id` | `UUID NOT NULL` | primary key |
| | `card_id` | `UUID NOT NULL` | `(board_id, card_id)` → `card (board_id, id)` |
| | `text` | `TEXT NOT NULL DEFAULT ''` | |
| | `checked` | `BOOLEAN NOT NULL DEFAULT FALSE` | |
| | `sort_key` | `TEXT COLLATE "C" NOT NULL` | order on the list ([D20](#d20)) |
| | `deleted` | `BOOLEAN NOT NULL DEFAULT FALSE` | |

- `sort_key` uses the `"C"` collation, so PostgreSQL compares keys byte by byte, the same way as Kotlin. The default collation follows language rules and would order fractional keys differently.
- The card key is `(board_id, id)`, so a stroke or an item points to its card with both columns.
- A stroke has `z` like a card: later strokes are drawn on top.
- The phone needs no new tables: Room keeps each card as one JSON row ([D21](#d21)), and the strokes and items go inside it.
- **Not added:** `created_at` / `updated_at` (the order comes from sequence numbers, and the history is in `operation`); the author of a stroke or item (it is in `operation` and not shown); a `CHECK` on `type` (types are checked by `BoardRules`, like colors).

### D50

**Strokes, list items and list titles have limits**, constants in `BoardRules` next to `MAX_CARDS` ([D27](#d27)):

| Limit | Value |
|---|---|
| Strokes per drawing card | 150 |
| Strokes on the whole board | 600 |
| Points per stroke | 300 |
| Items per list card | 50 |
| Characters per list item | 200 |
| Characters in a list title | 100 |

- Stroke points are `[x, y]` pairs of whole numbers in card coordinates (0–200), which is precise enough for drawing and keeps the JSON short: under 10 bytes per point. The sizes below assume 18 bytes, so they are on the safe side.
- While drawing, the app skips a point closer than a few board units to the previous one. The stroke looks the same with several times fewer points, so the limits are practically never reached.
- A change over a limit is refused: `CARD_STROKE_LIMIT` for a full drawing card and `BOARD_STROKE_LIMIT` for a full board, and `INVALID` for the other limits. The two stroke reasons are separate, so the app says what is full and what helps: "This drawing is full – start a new drawing card" or "The fridge has too many drawings – delete some to draw more", like "The fridge is full" for cards. Each constant is added together with the change it limits (strokes in 4.2, list items and titles in 4.4).
- **Why:** Room keeps a card as one row, and Android cannot read a row much bigger than about 2 MB; a full drawing card is about 0.8 MB (150 × 300 points × 18 bytes). The `snapshot` carries the whole board in one message, so the limit for the whole board keeps its worst case at about 3.2 MB (600 × 300 × 18 bytes) instead of 32 MB (40 full drawing cards). Measured in `FullBoardSizeTest`: a board with 600 strokes of 300 points is 1.9 MB and is written in about 0.2 s; one full drawing card is under 0.5 MB. A real fridge drawing has tens of strokes and stays well under 1 MB. Commercial boards also have limits set high enough not to be noticed: Jamboard 20 frames per board, Miro 100,000 objects.
- The server already accepts list and drawing cards from a modified app, before their editors exist (4.2, 4.4). Accepted: such a card cannot be edited but can be deleted, and the app does not offer these types yet ([D47](#d47)).
- **Revisit when:** the test with a full board (step 4.2) or testing on real devices shows that the size or the loading time is too big; the values are in one place.

*Amended by [D54](#d54): a sort key of a list item has at most 100 characters.*

### D51

**The text of a list item and the title of a list are sent once, when editing ends**: on Enter, when the field loses focus, or when the list is closed. If two people edit the same item at the same time, the change that arrives later wins. Details [S5](#s5).

- While someone types, the field keeps their own text. Changes from others to the item being edited do not replace it, so the text and the cursor never jump.
- The others see the finished item, not the typing letter by letter.
- A text card keeps saving while typing ([D46](#d46)), because its exclusive lock lets only one person write ([S2](#s2)). A list is shared ([D48](#d48)), so sending every keystroke would let two people overwrite each other letter by letter and mix their texts.
- Accepted: when two people edit the same item within the same few seconds, the text of the one who finished first is replaced without a warning. An item is a few words, so this is rare, and the item never ends up as a mix of both texts.
- **Why:** the simplest way to avoid mixed text without new locks; the rule is the same as for checking an item (last write wins).
- **Rejected:** sending while typing (two people in one item overwrite each other on every keystroke); a lock on a single item (no conflict at all, but locks are per card today, so the protocol, the server and the app would all change for a rare case).
- **Revisit when:** testing on real devices shows that people often edit the same item at once; then a lock on a single item is the next step.

### D52

**A list is opened with the shared lock purpose `EDIT_LIST`, which the server grants only on list cards. An expired `EDIT_LIST` lock is given back when the phone renews it, like `DRAW`.** Amends [D48](#d48).

- `EDIT_LIST` is shared only with `EDIT_LIST`, so while anyone is in a list nobody can move it, and while someone moves it nobody can open it. `DRAW` is not granted on a list and `EDIT_LIST` not on a drawing.
- Changing the title or an item needs no lock of its own, like a stroke ([S3](#s3)): the later change wins ([S5](#s5), [D51](#d51)).
- Giving back an expired list lock loses nothing: the others may change the same list while the lock is valid too, and two changes of one item are settled by [D51](#d51) either way. Without it, a short pause in the network would throw a person out of a list with the message that someone else is using it.
- **Why:** the same rules as a drawing, because a list is shared in the same way; one purpose per card type keeps the server check simple (a purpose fits one card type).
- **Rejected:** opening a list with `DRAW` (the name would mislead, and the server could not tell a list from a drawing when granting it); not giving the lock back like a text lock (the person would be thrown out for nothing).

### D53

**The fractional indexing library ([D20](#d20)) is a dependency of `shared`, not `sync`. The board rules refuse an `item.add` whose sort key the library would not accept.** Amends [D20](#d20).

- The library says that a key is wrong only by throwing an exception. A wrong key sent by a modified app would be stored and sent to every phone, and a phone adding an item after it would crash. The server checks each new key with the library, so a wrong key never reaches the board.
- The phone makes new keys with the same library, through `sortKeyAfter` in `shared`.
- **Why:** the board rules are in `shared` and run on the server and on the phone, so the check belongs there; copying the library's rules for a valid key by hand would be about 15 lines that could disagree with it.
- **Rejected:** checking only that the key is made of the 62 allowed characters (the library also requires a valid first character and a matching length, so a key like `zz` would pass and still crash a phone).

### D54

**A sort key of a list item has at most 100 characters (`MAX_SORT_KEY_LENGTH` in `BoardRules`). An `item.add` with a longer key is refused with `INVALID`.** Amends [D50](#d50).

- The other limits of [D50](#d50) keep a board small, but a sort key had no limit, so a modified app could send keys of thousands of characters and make the board much bigger than [D50](#d50) assumes.
- Keys made by the app stay short: adding 50 items at the end of a list gives keys of 2–3 characters. A key grows by about one character for every few items put again and again between the same two items, so 100 characters leave plenty of room for reordering (step 4.5).
- **Why:** the same rule as the other limits: one constant next to the others, checked on the server and on the phone.
- **Revisit when:** reordering (step 4.5) shows that real keys come close to the limit.

### D55

**A list item is moved by dragging its handle (a reorder icon at the start of the row), built with the [Reorderable](https://github.com/Calvin-LL/Reorderable) library (`sh.calvin.reorderable`). The items are shown in a `LazyColumn` whose items animate to their new places (`Modifier.animateItem()`), so the others see a moved item slide to its place instead of jumping.**

- While the finger moves, only the dragging phone changes the order on its screen. When the finger is lifted, the app sends one `item.move` with a sort key between the item's new neighbours ([D20](#d20)), like `sortKeyAfter` for a new item.
- The others see no live drag; the item slides to its new place when the change arrives. The same animation runs on every phone, whoever moved the item.
- A handle instead of a long press on the row: each row holds a text field and a checkbox, and a long press in a text field selects text, so the whole row cannot also start a drag. A separate handle is the usual pattern for rows with controls, and it makes the action easy to find.
- **Why:** Compose has no official API for reordering a list by drag, and Reorderable is the widely used library for it (Apache 2.0, maintained, also supports `Column`). Writing the gesture by hand would be about 100 lines of offsets and swaps to test. `animateItem()` is part of Compose.
- **Rejected:** a long press on the row (clashes with text selection in the item's field); dragging written by hand (more code for the same result); a live preview of the drag for the others, like `drag` for cards ([T9](#t9)) (a new message in the protocol, the engine and the screen, for little gain on a short list); no animation (the order would change in one frame and nobody would see what moved).
- **Revisit when:** Compose gets an official drag-to-reorder API, or the library stops being maintained.

### D56

**A large roadmap stage is split into parts. Each part gets its own branch and its own Pull Request, merged before the next part starts.** Amends [D25](#d25).

- Stage 5 has five parts, in this order: integration test; leaving the house, undo and fixes; cloud; UI polish; demo ([roadmap](roadmap.md#stage-5--finish-28-nov--31-dec)).
- Everything else from D25 stays: each step is one commit, CI runs on every push, Rebase and merge.
- **Why:** Stage 5 grew from four steps to about twenty in unrelated areas (tests, cloud, UI). One Pull Request for all of it would be too large to review, and `main` would get none of it until the end. Smaller Pull Requests with one topic each are the usual practice.
- **Rejected:** one Pull Request for the whole stage (D25; too large here); one Pull Request per step (overhead, as in D25).

### D57

**The second level of the convergence test ([D19](#d19)) is an integration test: the real server, WebSockets, JSON and PostgreSQL, with `SyncEngine` clients but no app screens. An end-to-end test is one that also goes through the app's screens, planned in step 5.13.** Amends [D19](#d19).

- The integration test runs three phones, random changes of every kind with locks and one reconnect, and checks that every phone ends with the board saved in PostgreSQL and that the server saved every kind of change.
- **Why:** In the usual test pyramid an end-to-end test covers the whole system as a person uses it, screens included. Calling the server-level test "end to end" would be wrong.

### D58

**A member leaves a house from the menu next to "Invite" on the board ("Leave house"), after a confirmation. The server revokes the phone's token by deleting its member row, and the app forgets the token, the saved board and the sync data and goes back to Join / Create. Leaving needs the server, but the menu item is never disabled.**

- The confirmation says that coming back needs the invite code. Its buttons are "Cancel" and "Leave", a label that names the action instead of "OK". The phone does not know the house name, so the confirmation does not show it.
- The app sends `POST /api/houses/leave` with its token, and the server deletes the member and answers `204`. Only then does the app forget the membership, close its WebSocket and clear the board, so a failed request leaves everything as it was.
- `401` also counts as left, because the token is no longer valid, so the app clears its data. Leaving twice gives the same result.
- No table refers to `member`; the operation log stores the `clientId`, so the board history stays.
- The house stays when its last member leaves: the board and the invite code still work.
- The menu item works also when the board is view only. Without a network the request fails with "Cannot reach the server" and the phone stays in the house. If the server removed the member but its answer was lost, the phone can no longer connect, so the board stays view only; leaving again gets `401` and finishes the job. A disabled item would keep such a phone in the house for good.
- **Why:** Clearing only the app would leave a valid token on the server. Revoking a token on the server right away is the standard for logging out ([RFC 7009](https://www.rfc-editor.org/info/rfc7009)), and here it is simple, because the server checks every token in the database ([D34](#d34)). `POST` matches the revocation endpoint of RFC 7009 and the existing `POST /api/houses/join`.
- **Rejected:** leaving only on the phone (the token stays valid and the member stays in the house); leaving offline and revoking the token later (a stored token to send after the reconnect, more code and state for a rare action); deleting the house with its last member (deletes a board someone may come back to).
- **Revisit when:** user accounts are added, or one person can be a member of several houses.
- **Amended by [D69](#d69):** "Invite" is no longer a button next to the menu, but the first item of the same menu.


### D59

**Deleting a card happens at once for everyone, and a snackbar "Card deleted · Undo" lets the person who deleted it bring it back. Undo sends a new operation, `card.restore`, with only the card's ID. The server takes the card from its database, where it was only marked as deleted ([S4](#s4)), checks it and sends the whole card to everyone.**

- A card can also be deleted by dropping it on a trash bin that shows at the bottom of the screen while a card is dragged. It gives the same Undo.
- The card comes back with the same ID, its strokes and its list items, on top of the others (its `z` is the `seq` of the restore, like a move, [D7](#d7)).
- The server refuses the restore when no deleted card has this ID (`NOT_FOUND`, also for a card that is on the board, because the database holds it as not deleted), or when the board has no room for the card or its strokes (`CARD_LIMIT`, `BOARD_STROKE_LIMIT`). The app then shows the reason.
- The phone's `card.restore` has no card in it, so it changes nothing on the phone until the server answers; the card shows up a moment later. The server always takes the card from the database, never from the phone, so a phone cannot slip in content that breaks the limits.
- Only the phone that deleted the card offers Undo, and only while the snackbar is shown. A refused deletion hides the snackbar, because its message replaces it.
- **Why:** On a shared board a deletion must be visible to everyone at once. The usual Material pattern is to act at once and offer Undo in a snackbar instead of asking first ([Material snackbars](https://material.io/components/snackbars), [Android](https://developer.android.com/training/snackbar/action)). A message from a phone may have at most 16 KB ([D35](#d35)), but a drawing card can have hundreds of kilobytes, so the phone cannot send the card back; the database still holds it.
- **Rejected:** sending the whole card from the phone (does not fit in one message for drawings; raising the limit would weaken [D35](#d35)); keeping recently deleted cards in the server's memory (lost on a restart, and the database already holds them); sending the deletion only after the snackbar is gone (the others keep seeing the card and may open it, and the late deletion may be refused, so the card "comes back" with an error); keeping deleted cards on the board with a flag (changes the board model everywhere, and the board grows with deleted cards).

### D60

**The UI uses a warm, minimal fridge-door style, with cream surfaces, a green accent and four pastel paper colors.**

- Keep the existing board geometry, gestures, card types and synchronization behavior.
- Use Material 3 components with an app color scheme. Put the header and connection information outside the board viewport so they do not cover cards.
- Start with the theme and board, then polish editors, then house entry and invitations. Launcher icons and the splash screen are a separate step.
- The first pass is a light theme; dark and dynamic color remain part of the later theme polish in roadmap step 5.11.
- Why: make the shared fridge recognizable while keeping notes and drawings easy to read.


### D61

**The drawing editor fits its content; connected members appear as initials and names, and diagnostics open only on request.**

- Only the square drawing canvas has the card color. Its pen toolbar sits below it on the neutral editor surface, with a 20 dp gap.
- Member magnets use existing display names, with a stable background color derived from the name. Photos and avatar uploads are outside this change.
- A small Debug button opens connection details in a dialog. Both are available only in debug builds.
- Why: remove unused space and keep technical information from competing with the shared board.
- **Amended by [D84](#d84):** the connection details open in the release build too, behind the app version.


### D62

**Amended by [D64](#d64): the decorative door fills the viewport independently of board geometry.**

**A shared fridge-door illustration and enamel finish connect the board, house entry and invitation screens.**

- Draw a light enamel surface, a fine rim and a slim handle behind the board content. They have no gestures or actions.
- Reuse the same door artwork in the welcome screen, invitation and empty board. Member initials look like small pastel magnets.
- Board dimensions, card coordinates, content, gesture handling and synchronization stay unchanged. Launcher icons and the splash screen remain a separate step.
- Why: make the fridge metaphor recognizable throughout the existing flow without adding visual noise or new product behavior.


### D63

**Every board card looks like paper pinned with a small red magnet.**

- The magnet has a shaded edge, a soft cast shadow and a small highlight. The same red magnet appears on the fridge illustration.
- Reserve room above text and list previews. Fit the drawing preview into a smaller square below the magnet, preserving its proportions and stored coordinates.
- The magnet is decorative and belongs to the card; it has no separate gesture or accessibility action. Card dimensions and editing behavior stay unchanged.
- Why: make the paper-on-a-fridge metaphor clear without covering the content.


### D64

**The fridge door fills the available viewport between the header and footer, with an 8 dp margin on every side.** Amends [D62](#d62).

- The enamel finish, rim and handle belong to the viewport background, outside the board transform.
- The logical board still fits without stretching. Pan, zoom, card coordinates and square drawing previews keep their existing behavior.
- Why: avoid large gaps above and below the door on tall phones while keeping the board geometry consistent across devices.


### D65

**Use the approved fridge artwork as an adaptive launcher icon and on the system splash screen.**

- Keep the cream fridge, yellow note and red magnet. The foreground has transparency; both the icon background and splash use the same `launcher_background` color, #315C4C.
- Inset the foreground to keep the fridge inside launcher masks. The splash uses the same foreground drawable.
- Use AndroidX core-splashscreen 1.2.0 for the supported Android versions. Keep it visible only while the local membership state is loading, with no artificial delay and no wait for a network connection.
- Why: consistent branding from the launcher to the first app screen, using the platform launch flow.


### D66

**Show read-only offline mode as a compact amber badge in the board footer.**

- Combine a crossed-out Wi-Fi icon with the text "Offline · View only". The icon is decorative; the text carries the meaning.
- Fade between the badge and connected members. Keep a minimum footer height so ordinary connection changes do not move the board.
- Announce the status politely to accessibility services. Reconnect and read-only rules are unchanged.
- Why: keep a persistent connection warning clear without making it compete with the shared fridge.


### D67

**The lock rules live in their own class, `CardLocks`, which `HouseRoom` owns.** Amends [D23](#d23).

- `CardLocks` remembers who holds which card and until when, and answers the lock questions: may this phone take the card, does a lock block this change, which locks have expired.
- It sends no messages. `HouseRoom` tells the phones about granted, denied and changed locks.
- It has no mutex of its own. `HouseRoom` calls it only while holding its own mutex ([D11](#d11)), so a second lock would protect nothing.
- **Why:** `HouseRoom` had grown large; the lock rules are a separate topic and are easier to read on their own.
- **Rejected:** a separate mutex in `CardLocks` (all calls already go through the `HouseRoom` mutex).

### D68

**The board shows a loading indicator only while the phone has no board at all. A board saved on the phone is shown at once.**

- No board yet (first entry into a house, or nothing saved): a Material 3 contained `LoadingIndicator` with "Loading your fridge…" in the middle of the fridge door, until the first snapshot or catch-up arrives. Adding cards is not offered meanwhile.
- A saved board: the cards show at once, while the footer says "Connecting…" during a connection attempt. The "Offline · View only" badge ([D66](#d66)) stays for the time without a connection.
- The sync engine knows whether a board is loaded: a restored board with a sequence number above 0, or any snapshot or catch-up from the server. Leaving the house forgets it ([D58](#d58)).
- The indicator uses the default shapes in the theme color. Custom shapes may come with the UI polish (roadmap 5.11).
- The indicator is still an experimental API (`@ExperimentalMaterial3ExpressiveApi`) in the stable Material3 1.5.0, the first release that has it, so `material3` is pinned to 1.5.0 above the Compose BOM (this amends [D47](#d47), which named 1.4). The newest BOM (2026.11.01) would bring Compose 1.13, which needs compileSdk 37.1.
- **Why:** an empty fridge looks like a house without cards. Offline-first apps show saved data at once and refresh it without blocking the screen (Android "Build an offline-first app"). The expressive loading indicator is meant for short waits, like the first snapshot.
- **Rejected:** a skeleton of placeholder cards (the board is free-form, so placeholders would show cards that do not exist); a full-screen spinner on every start (it would hide a board the phone already has).

### D69

**"Invite" is the first item of the house menu (the three dots), above "Leave house". The empty fridge also shows an "Invite" button.** Amends [D39](#d39) and [D58](#d58).

- The header keeps only the house menu, which leaves room for the name of the house (roadmap 5.2b).
- The dialog with the code is the same as before; only the way to open it changes.
- **Why:** Material keeps only frequently used actions visible in the top app bar and puts the rest in the overflow menu, most used first. Inviting is rare: when the house is new and when someone moves in. A new house has an empty fridge, so the button there is where inviting is needed most.
- **Rejected:** a visible "Invite" button in the header (it would leave little room for the house name); an icon-only button (less clear than a label).

### D70

**The board header shows the name of the house. The server returns `houseName` in the create and join responses, and the phone saves it with the membership, like the invite code ([D38](#d38)).** Amends [D38](#d38).

- The name is read from the server once, when the phone creates or joins the house. Every later start reads it from the phone, also without a network.
- Phones that joined before this change have no saved name, so it is optional in the saved membership and the header then shows "Fridgeboard".
- The board screen gets the name and the invite code from its own `BoardViewModel`, which reads the membership from `HouseRepository`. `MainViewModel` only chooses the screen and passes no data to it.
- A long name is cut with "…" in the header.
- **Why:** the same pattern as the invite code, so nothing new to learn. Google's architecture guidance gives each screen its own UI state from the data layer and passes only the minimum between screens.
- **Rejected:** sending the name over the WebSocket with the board (it mixes house details with board sync and needs a connection); passing it through `MainViewModel` as a screen parameter (the screen router would carry data of the board header).
- **Accepted risk:** the name cannot change; if renaming a house is added one day, phones need a way to refresh it.

### D71

**The app ignores fields it does not know in the server's HTTP answers (create, join). The server still refuses unknown fields in what it receives.**

- Set once for the app's HTTP client: Ktor's default JSON settings with `ignoreUnknownKeys = true`.
- Adding a field to an answer is then a backwards-compatible change: an older app keeps working without it. A field that is removed or changes its meaning is still a breaking change, handled by the protocol version (roadmap 5.1c).
- WebSocket messages are not changed: an unknown kind of message is skipped, but a known message that cannot be read ends the connection, because skipping a change would leave the phone with a different board.
- **Why:** the "tolerant reader" rule used for evolving APIs: clients tolerate new response fields, servers stay strict about their input. Without it an app released before `houseName` ([D70](#d70)) could not read the answer, although the server had already added the member.
- **Accepted risk:** a typo in the name of an optional field passes silently instead of failing.

### D72

**`hello` carries the app's protocol version. The server refuses an app older than the oldest version it supports with the error `UPDATE_REQUIRED`, and the app then stops connecting and shows only an "Update needed" screen.**

- The version is the number `PROTOCOL_VERSION` in `shared`, so the app and the server are built with the same value. A missing version counts as `0`, an app released before this change.
- The version is raised, together with the server's oldest supported version, for a change older apps cannot read: a new or changed field or value in a WebSocket message they know, or a removed message. A new kind of server message does not raise it, because older apps skip it ([D71](#d71)).
- The version is sent only in `hello`, so it is checked once per connection, before the phone joins the board.
- The app remembers the refusal until it is restarted, does not reconnect, also not after coming back from the background, and shows a message without a link: the app is not in a store, so there is nothing to link to yet.
- **Deploy order:** the server goes first. An older server cannot read the new `hello` and refuses it with `INVALID_MESSAGE`; the app then keeps reconnecting until the server is updated.
- **Why:** the usual way to evolve a protocol: the client says which version it speaks and the server decides, as in an HTTP API version or a minimum supported app version. The WebSocket close codes have no code for "app too old", so the reason is sent as a message before closing.
- **Rejected:** checking the version in every message (no gain, the connection is checked once); a link to a store (no store listing).
- **Accepted risk:** apps built before this change do not know `UPDATE_REQUIRED`, so they stay "Offline" and keep reconnecting instead of showing the screen. They exist only on test phones and are rebuilt. A phone newer than the server is not handled; deploying the server first prevents it.

### D73

**The release build reads its server address and signing key from environment variables, accepts only an `https` address, and is optimized with R8.** The debug build stays as it is: the address from `local.properties`, cleartext allowed ([T6](#t6)).

- Variables: `FRIDGEBOARD_RELEASE_SERVER_URL`, `FRIDGEBOARD_KEYSTORE_FILE` and `FRIDGEBOARD_KEYSTORE_PASSWORD`. The key alias is `fridgeboard`; the key uses the keystore password.
- An address that does not start with `https://` stops the build. The WebSocket then uses `wss`, and Android's default blocks cleartext in release anyway.
- A key without an address stops the build, so a signed app cannot point nowhere. Without a key the release build stays unsigned with a placeholder address: CI still builds it with R8, but it is for no one's phone.
- R8 is turned on with the `optimization` block of the Android Gradle plugin, which also removes unused resources. The libraries in use bring their own keep rules; the release build is checked by hand on a phone, and a keep rule is added only for what breaks.
- The keystore and its password stay outside the repository (`*.jks` is ignored). Losing the key means testers must reinstall the app.
- The password is not stored as a permanent variable; it is set only in the terminal session that builds the release.
- **Why:** environment variables are the usual way to give a build its secrets, the same locally and in GitHub Actions secrets (roadmap 5.7). Google recommends R8 for every release build: the APK is several times smaller and the app faster.
- **Rejected:** keeping the release address and passwords in `local.properties` (machine only, no path to CI); release without R8 (larger and slower, against the official guidance).
- **Accepted risk:** a crash in release shows shortened names; it is read back with the `mapping.txt` the build writes (roadmap 5.9).
- **Amended by [D80](#d80):** the release build has the Cloud Run address by default; `FRIDGEBOARD_RELEASE_SERVER_URL` only overrides it, so a signed build no longer needs it.

### D74

**The debug build has the application ID suffix `.debug`, so the debug and the release app can be installed on one phone side by side.**

- Debug is `com.fridgeboard.debug`, release stays `com.fridgeboard`, the ID a published app keeps for good.
- **Why:** the two builds are signed with different keys, and Android refuses to install an app over one with the same ID and another key. Without the suffix, trying the release build ([D73](#d73)) means removing the debug app and its saved house. Google's build variants guide suggests this suffix for exactly this case.
- **Rejected:** one ID for both builds, removing one app before installing the other (loses the phone's data every time).
- **Accepted risk:** after this change a phone sees debug as a new app and joins the house once more. Both apps have the same name and icon on the launcher.

### D75

**The server runs on Google Cloud Run and the database on Neon's free PostgreSQL plan.** Amends [T6](#t6).

- Cloud Run runs the server image from Artifact Registry and gives it an `https` address. The service has at most one instance and a request timeout of 60 minutes, the longest a WebSocket may stay open; the app reconnects after it anyway ([S7](#s7)).
- Neon is a regular PostgreSQL, so Exposed and Flyway work without changes; only the database address changes, and it requires an encrypted connection. The database address and password are kept in Secret Manager.
- Both stay within free plans. Google still needs a billing account with a payment card, so a budget alert is set up first, before any other resource.
- The next steps build on this: deployment from GitHub Actions without stored keys, through Workload Identity Federation (roadmap 5.7); the same setup in Terraform, with its state in a Cloud Storage bucket (5.8); dashboards and an alert in Grafana Cloud, reading Google Cloud Monitoring (5.9).
- **Known issue:** while a new version is deployed, Cloud Run briefly runs the old and the new instance together, each with its own locks ([D11](#d11)). This is checked and handled in roadmap 5.6.
- **Why:** the goal of the cloud part is to learn how a service is deployed and run the way teams do it. Cloud Run is the simplest managed way to run a container with WebSockets. Neon is a managed PostgreSQL that is free for good, while the smallest Cloud SQL instance costs about $9 a month and the Google Cloud free trial credit was already used on this account.
- **Rejected:** Cloud SQL (all in one provider, but paid every month); a free e2-micro virtual machine with Docker Compose (free and always one instance, but it teaches little about managed cloud services); AWS (App Runner does not support WebSockets and is closed to new customers; ECS Fargate with a load balancer needs more setup and costs money); Render's free plan (the server sleeps after 15 minutes and the free database expires after 30 days); Supabase's free plan (a project is paused after a week without use); Fly.io (unclear free allowance, paid PostgreSQL).
- **Accepted risk:** Neon suspends the database after 5 minutes without use, so the first query after a pause is slower. Terraform needs two providers, Google and Neon, and Neon's is still in beta.

### D76

**The server is deployed by its own GitHub Actions workflow, `deploy.yml`, after a push to `main` that changes the server, `shared` or the build setup. The workflow signs in to Google Cloud without a stored key, through Workload Identity Federation.**

- The workflow runs only for paths the server is built from: `server/`, `shared/`, `gradle/` and the Gradle build files. A change to the app alone does not deploy, so phones are not disconnected for nothing.
- Before deploying it runs the server tests itself. Then it builds the image the same way as by hand ([D75](#d75)), tags it with the commit hash, pushes it to Artifact Registry and deploys it to Cloud Run.
- The deploy changes only the image. The database settings, the secret and the limit of one instance stay as set on the service.
- GitHub gets a short-lived token from Google that only this repository can use. It acts as its own service account, `github-deployer`, which may only push images to the repository and deploy the Cloud Run service as `fridgeboard-server`.
- The project, the token provider and the service account are written at the top of the workflow, not kept as secrets: none of them gives access on its own, and they are reviewed with the workflow.
- The app is not built by this workflow; the release build still needs the keystore password ([D73](#d73)).
- **Why:** deploying after every reviewed merge is the usual continuous deployment. Workload Identity Federation is the way Google and GitHub recommend instead of a JSON key, which would never expire and could leak. A separate workflow keeps `ci.yml` unchanged and uses GitHub's built-in path filter instead of an extra action.
- **Rejected:** a deploy job in `ci.yml` (it would deploy after every merge, also for app-only changes, or need an extra action to filter paths); a service account key in GitHub secrets (long-lived and easy to leak); deploying on every push to any branch (unreviewed code in the cloud).
- **Accepted risk:** a change that affects the server through a path not on the list is not deployed until the next server change; the list is kept next to the workflow trigger.

### D77

**The Google Cloud setup is described in Terraform in the `infra/` folder. Terraform takes over the resources created by hand with `import` blocks, keeps its state in a Cloud Storage bucket, and is run locally.**

- `infra/` sits next to the Gradle modules but is not one of them.
- Terraform manages the enabled services, the image repository with a cleanup policy, both service accounts, the empty `database-password` secret, the permissions, the Workload Identity pool and provider for GitHub ([D76](#d76)), the Cloud Run service and the budget.
- The secret's value is not in Terraform: Terraform would store it in plain text in its state. It is added by hand, as before ([D75](#d75)).
- Neon is not in Terraform. Its provider is still in beta and the database is created once in Neon's console.
- The image of the Cloud Run service is ignored by Terraform, because the deployment workflow changes it after every server change.
- The state is kept in a versioned Cloud Storage bucket, created once by hand, because Terraform needs it before it can create anything.
- The image repository keeps the five newest images and deletes older ones, so it stays within the free 0.5 GB.
- **Why:** infrastructure as code is the usual way to keep cloud setup reviewable and repeatable; `import` blocks, available since Terraform 1.5, keep the takeover in the reviewed code instead of one-off commands. A shared state in a versioned bucket is what HashiCorp and Google recommend.
- **Rejected:** creating everything again from Terraform (the service address and the deployed version would change); running Terraform in GitHub Actions (it would need wide permissions, with one person making infrastructure changes); Neon in Terraform (a beta provider for one database).
- **Accepted risk:** a change made by hand in the console is not in the code until it is written into `infra/`; `terraform plan` shows such a difference.

### D78

**Monitoring has two parts: an alert in Google Cloud Monitoring when the server stops answering, and a dashboard in Grafana Cloud's free plan that reads the server's metrics from Google.** Both are set up in Terraform where Terraform can describe them ([D77](#d77)).

- An uptime check calls `/health` every 5 minutes from three regions with a 10-second timeout, long enough for the server to start after sleeping ([D75](#d75)). An alert policy sends an email when the check fails for several minutes in a row.
- The email address is a Terraform variable kept out of the repository.
- Grafana reads Cloud Run's built-in metrics (requests, errors, response time, instances, memory) through Google Cloud Monitoring; the server's code does not change.
- Grafana signs in as its own service account, `grafana-reader`, which may only read metrics, with a key stored only in Grafana. The dashboard is kept as a JSON file in `infra/grafana/`.
- **Why:** the alert lives where the metrics are, so it works even when Grafana does not, and uptime checks and their alerts are free at this size. Grafana is the widely used tool for dashboards across providers. Google's Cloud Run page already shows the same charts, so Grafana is there to learn the usual tool, not because the project needs it.
- **Rejected:** the alert in Grafana (one more part that has to work for the alert to fire); Grafana signing in through Workload Identity Federation (the dashboard would work only while someone is signed in, and Grafana's alerts not at all); crash reports from the app with Firebase Crashlytics (a separate platform and app changes, not part of learning the cloud); the server's own metrics through OpenTelemetry (its Ktor integration is still alpha).
- **Accepted risk:** the Grafana key does not expire; it can only read metrics and is deleted with the service account.

### D79

**A `terraform.yml` workflow checks the Terraform code after every change in `infra/`: formatting (`terraform fmt -check`) and the configuration (`terraform validate`). It has no access to Google Cloud; `plan` and `apply` stay local ([D77](#d77)).**

- `terraform init -backend=false` downloads the providers without reading the state, so the workflow needs no sign-in.
- **Why:** a typo or a wrong format is caught before anyone runs `apply`, at no risk to the cloud.
- **Rejected:** `plan` on every pull request and `apply` after a merge to `main`, the usual setup in teams. Its service account would need almost full control of the project and the billing budget, in a public repository, for changes one person makes every few weeks.

### D80

**The release build has the server's Cloud Run address in `app/build.gradle.kts`. `FRIDGEBOARD_RELEASE_SERVER_URL` only overrides it. Amends [D73](#d73).**

- The address must still start with `https://`, also when it comes from the variable.
- The override is for the fallback: the server on a laptop behind a Cloudflare tunnel ([T6](#t6)).
- **Why:** the address is not a secret, since anyone can read it from the APK, and it no longer changes: Cloud Run keeps it for the life of the service ([D75](#d75)). It was a variable because the first server was a tunnel with a new address on every start. With it in the repository, any clone builds a working app, as with the production address of most Android apps.
- **Rejected:** keeping only the variable (every build needs the address from somewhere outside the repository).
- **Accepted risk:** a new server means a code change and a new build, which the history then shows.

### D81

**Rate limits count the phone's address taken from the last entry of the `X-Forwarded-For` header, through Ktor's `XForwardedHeaders` plugin with `useLastProxy()`.** Amends [D35](#d35).

- On Cloud Run every request reaches the server through Google's proxy, so the server saw the proxy's address for every phone. All phones shared one limit: five wrong invite codes from one person blocked joining for everyone for a minute.
- Google's proxy adds the address it was called from at the end of `X-Forwarded-For`. Entries before it are sent by the phone itself and could be made up to get a fresh limit, so only the last one is used.
- Without the header, for example on a laptop with Docker Compose, the server uses the address of the connection, as before.
- **Why:** `XForwardedHeaders` is Ktor's own plugin for a server behind a proxy, and the last entry is the only one a client cannot write when the proxy appends to the header.
- **Rejected:** the first entry, the plugin's default (anyone can reset their limit by sending a made-up address); limits per invite code instead of per address (a wrong code has no house to count against, so guessing would not be slowed down).
- **Accepted risk:** phones on one mobile network can share one public address (carrier NAT) and then share a limit. Five wrong codes a minute is rare enough for a household board. Google does not describe the header's exact shape on Cloud Run's own address, so the fix is checked once on the deployed server.

### D82

**Answers about locks reach every open window of the app, and a card the phone holds in one window does not open or move in another.**

- The phone's locks are kept per card in the one sync engine that all windows share; the server knows the phone, not the window.
- Lock grants, lock denials and rejected changes reach every open board window. Only the window that waits for a card opens it on a grant. Before, each answer reached a single window, so with two windows a granted card could open nowhere while its lock was renewed forever (roadmap 5.15).
- A closed window gives back the card it has open, waits for or moves, through a scope that lives as long as the app, because another open window keeps renewing all of the phone's locks.
- A window does not open or move a card the phone holds for another window and shows "This card is open in another Fridgeboard window". Giving that lock back would take it from the window that is still editing, and its text would not be saved.
- **Why:** Android lets one app have several windows (split screen, a second task), and they share one process. One lock per card for the phone keeps the protocol unchanged.
- **Rejected:** locks per window, with a window ID in every lock message (more protocol for a rare case); allowing only one window with `launchMode="singleTask"` (hides the cause, and Google advises against changing launch modes without need).
- **Accepted risk:** a rejection or a lock denial shows its message in every open window, not only in the one where it happened.

### D83

**A text change carries the text the phone saw before it (`expectedText`). The server refuses the change with `TEXT_CHANGED` when the card's text is different by then.** This is optimistic concurrency control, the same idea as HTTP `If-Match` or a version column in a database, with the text itself as the version.

- The case it fixes: A loses the connection with a text change not yet confirmed. A's lock expires, B changes the same text and gives the lock back. A comes back and sends the old change again ([S1](#s1)); it took the free lock for itself and overwrote B's text (roadmap 5.16).
- The phone fills in `expectedText` from the board it shows, its own unconfirmed changes included, so a person typing in several steps is never refused by their own earlier change.
- A refused change disappears from the phone, which shows "Someone else changed this card first, so your text was not saved". B's text stays.
- `expectedText` belongs to the mutation, not to the operation: the server neither saves nor sends it to the others, so older apps see no new field. Older apps do not send it and are not checked, so they never get `TEXT_CHANGED` either. The protocol version stays the same ([D72](#d72)). The server must be deployed before the app that sends the field, which the deployment on every merge already does ([D76](#d76)).
- Only text is checked. Moves need no check, because the later move simply wins; lists and drawings merge item by item and stroke by stroke ([S3](#s3), [D51](#d51)).
- **Why:** the server stays the only judge ([S1](#s1)) and keeps every other change unchanged. Comparing the text needs no new column or version number per card, and a card's text is at most 500 characters.
- **Rejected:** dropping every unconfirmed text change after a reconnect (A would lose text after every short network break, also when no one else changed anything); checking only on the phone (the catch-up does not say who made each change, so the phone could not tell its own changes from others'); a version number per card (a new column and a protocol change for the same result).
- **Accepted risk:** what A typed while the connection was failing is lost when someone else changed the text in the meantime.

### D84

**The house menu has an About item. Its dialog shows the app name and version; tapping the version 7 times opens the connection details (diagnostics), also in the release build.** Amends [D61](#d61).

- The case it fixes: the diagnostics panel is a course requirement, but it existed only in the debug build, so the reviewed release APK had none (roadmap 5.17). The release APK also still had `versionName` 0.1.0 and `versionCode` 1 (roadmap 5.18).
- The app is meant to go to the store, so everyday users should not stumble on technical details. Tapping the version several times is the pattern Android itself uses for its developer options, so it is known and hard to trigger by accident. The tap gives no ripple, so nothing invites tapping.
- The debug build keeps its visible Debug button for daily work. Both open the same dialog, whose open state lives in `BoardScreen`.
- `versionName` follows semantic versioning and `versionCode` grows by one with every release. The GitHub release v0.8.0 still carried 0.1.0 inside the APK; this release is 0.8.5 (2), and 1.0.0 is kept for the store release.
- **Rejected:** a visible Diagnostics menu item (every store user would see it); holding the status bar or the house name (an unknown gesture, easier to trigger by accident, and the house name may get a real action later); a debug-only panel (the reviewer cannot see it).
- **Accepted risk:** the panel is hidden, so the reviewer has to be told how to open it.

### D85

**Every card on the board is one accessibility element with a description and an Open action, and every list checkbox is named after its item. UI Automator tests drive the main paths of the real debug app against the local server.**

- The case it fixes: cards and list checkboxes had no description, so TalkBack read nothing useful and a card could be opened only by a tap gesture. There were no UI tests (roadmap 5.19).
- A card reads as its type and content, for example "List card: Shopping, 1 of 3 checked" or "Drawing card, 2 strokes", followed by who uses it. The Open action is there only when the card may be opened. A list row keeps its text field, so only the checkbox gets the item's name; the whole row as one checkbox would check the item on every tap into its text.
- UI Automator, Google's tool for tests across the whole app and the system, runs the app as a person would: joining a house with an invite code, adding and editing a text, drawing and list card, and the view-only board without a network. The tests find elements by the same descriptions TalkBack reads.
- All tests share one house made through the server's API at the start, because the server allows only 10 new houses per address per hour ([D34](#d34)). Each test opens that house's board and joins it if needed, so the tests do not depend on their order.
- Without a network: only the app loses it, through `cmd connectivity set-package-networking-enabled` (Android 13 and newer). Airplane mode was tried first, but a test phone did not join its Wi-Fi again by itself afterwards.
- The tests run by hand with `./gradlew :app:connectedDebugAndroidTest`, because they need a device and the server. CI keeps running the other tests on every push.
- **Rejected:** Compose UI tests alone (they test one screen without the server and the system); Maestro (a separate tool outside Gradle and Kotlin); clearing the app's data before each test with the test orchestrator (every test would make a house and reach the server's limit).
- **Accepted risk:** moving a card is still a drag gesture only, so TalkBack users cannot move cards. The UI tests leave test houses on the local server.

### D86

**The board screen runs in portrait and keeps clear of the system bars. A new card lands next to the others without covering them, and tapping a card someone else is using says who uses it.** Fixes roadmap 5.20.

- **Portrait only:** the board is tall like a fridge door (1000 × 1600), so in landscape it shrank to a strip in the middle of the screen. `MainActivity` is locked to portrait. Android 16 and newer ignore the lock on large screens such as tablets, so the layout still has to work in landscape there.
- **System bars:** in landscape the header went under the navigation buttons and the camera cutout. The header and the bottom bars now keep clear of the system bars and the camera cutout (`WindowInsets.systemBars.union(WindowInsets.displayCutout)`) on their sides; not `safeDrawing`, which also holds the keyboard, as Google recommends for edge-to-edge apps.
- **New cards:** before, a new card moved only 30 units when another card lay at exactly the same spot, so it covered most of the card before it. Now the app tries spots next to each other around the middle of the visible part of the board, nearest first, 20 units apart, and takes the first one where the new card covers no other card. When the visible part has no such spot, the card lands in the middle shifted as before ([D7](#d7)), so a new card is always on the screen.
- **Card in use:** a text card someone else is using now takes a tap and shows "Anna is using this card" in the snackbar, like the other board messages ([D3](#d3)). The lock is not asked for. A drawing or a list can still be joined ([D48](#d48)).
- **Rejected:** a bigger cascade shift (cards still cover each other); the nearest free spot on the whole board (it may be off the screen); a grid that arranges cards by itself (cards are magnets you put anywhere); a Toast (the app shows its messages in the snackbar).
- **Accepted risk:** spots are tried on a grid around the middle, so a free space between cards that does not match the grid is not used. Moving cards stays a drag gesture only.

### D87

**When the database refuses a change itself, the server rejects that change with `INVALID` instead of dropping the connection. Any other save error still drops the connection, as before.** Fixes roadmap 5.22.

- The case it fixes: a failed save dropped the connection without an answer. The phone took it for a network problem, connected again and sent the same change, which failed the same way, forever. The house of that phone kept reconnecting and its later changes waited behind the refused one.
- PostgreSQL gives every error a five-character SQLSTATE code. Class `22` (data the database cannot take) and class `23` (a broken table rule, such as a duplicate key) fail the same way on every try. `PostgresBoardRepository` turns them into `ChangeRefusedException`, so `HouseRoom` does not need to know the database.
- `HouseRoom` then logs the house, the change and the error code, but not the database message, which may quote the card text. It remembers the mutation ID like any rejected change and sends `reject` with `INVALID`. The phone already undoes a rejected change and shows "This change is not allowed".
- Any other error, such as class `08` for a lost database connection, may pass on a retry. It still drops the connection, and the phone sends the change again after it reconnects, so nothing is lost while the database is down.
- `INVALID` and not a new reason: older apps cannot read a reason they do not know.
- **Rejected:** rejecting every failed save (a short database outage would throw away changes); a limit of resends on the phone (it cannot tell a refused change from a network problem); the Java `SQLTransientException` classes (the PostgreSQL driver does not use them).

### D88

**The server container runs as `fridgeboard`, a system user without root rights.** Fixes roadmap 5.23.

- The case it fixes: the `Dockerfile` had no `USER` line, so the server ran as root inside the container. Someone who took over the server process through a security hole would have had full rights in the container and an easier way out of it.
- The server only reads its own files and listens on port 8080, above 1024, so it needs no root rights. The files copied into the image stay owned by root and are only readable and runnable for the server, so it cannot change itself.
- The same image runs in Docker Compose and on Cloud Run ([D75](#d75)); neither needs a change.
- **Rejected:** a distroless image (a bigger change to the image and no shell for checking problems).

### D89

**The app has a Polish translation of every text and follows the language of the phone. Android 13 and newer also let people pick the app's language in the system settings; the app has no language switch of its own.** Fixes roadmap 5.24.

- The case it fixes: every text was in English only.
- The Polish texts are in `values-pl/strings.xml`. Android picks them by itself on a phone set to Polish; any other language gets English. Counted texts use Polish plural forms ("1 kreska", "2 kreski", "5 kresek").
- `generateLocaleConfig` lists the app's languages for Android 13 and newer, so Settings → Apps → Fridgeboard → Language can switch the app to Polish or English on its own. `res/resources.properties` names English as the language of the default texts.
- The app name, the Debug button and the numbers in the connection details are not translated.
- **Rejected:** a language switch in the app (Google's own apps also leave it to the system, the app has no settings screen, and a switch on every Android version needs `AppCompatActivity`); a link from the About dialog to the system language page (rarely seen in apps, and only for Android 13 and newer).
