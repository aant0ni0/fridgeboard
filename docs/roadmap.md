# Roadmap

The plan for building the MVP, split into stages with dates and small steps. **Each stage is one branch and one Pull Request; each step is one commit** on it, and the project builds after every step ([D25](decisions.md#d25)). Tick a box when its step is committed and CI is green.

**Deadline:** end of December 2026.

## Approach

The project is built in **vertical slices**, not layer by layer. The app is not finished first and the server second. Instead, one card type (text) goes through the whole system first: phone → server → other phone. After that, more features are added on top.

- **The done criteria are all about sync.** An app without a server meets none of them.
- **The app depends on the server's answers.** Locks, rejected mutations and "who is editing" only exist with a server, so screens built without it would have to be redone.
- **The riskiest part comes early.** Ktor and WebSockets are new technologies. Leaving them for the end would leave no time to fix problems.
- **Logic before plumbing.** In stage 2 the sync logic is built and proven by the in-memory convergence test before any network, database or Android code is added. If something breaks later, the cause is the plumbing, not the logic.

## Timeline

| Stage | Dates | Scope | Outcome |
|---|---|---|---|
| 0 | 9 – 12 Nov | Decisions, repository, documentation, project skeleton, CI | Ready to code |
| 1 | 12 – 22 Nov | Board with pan and zoom, text cards, no server | The board works on one device |
| 2 | 23 Nov – 6 Dec | Server, database, houses, WebSocket sync, reconnect, diagnostics | Two devices see the same changes live |
| 3 | 7 – 13 Dec | Locks, who is editing, offline view | People work together without overwriting each other |
| 4 | 14 – 23 Dec | Drawing with eraser, lists with checking and reordering | All card types |
| 5 | 28 Nov – 31 Dec | Integration test, leaving the house, undo, cloud deployment, monitoring, UI polish, UI and end-to-end tests, demo | Finished project |

Stage 2 is the largest risk, so it has two weeks. The convergence test starts already in stage 2 in its fast, in-memory form and grows with the project, instead of being left for the end. Stage 5 doubles as a time buffer; if earlier stages finish early, stretch goals are added in priority order.

**Checkpoint – 6 Dec:** if two phones do not sync live by then (step 2.7b), scope is cut right away, not in the last week. Cuts, in this order (none of them is an MVP item of the technical discovery):

1. Live drag updates every 50 ms (step 3.3) – the card jumps to its final position instead.
2. Live drawing progress (`stroke.progress` in step 4.2) – others see a stroke when it is finished.
3. ~~Convergence test through the real server (step 5.1) reduced to one scenario~~ – not needed, done in full.

## Done criteria

The project is finished when:

- [ ] at least **three devices** work in one house,
- [ ] changes appear on the other devices in **under 1 second**,
- [ ] **concurrent editing never loses data**,
- [ ] after reconnecting, **all devices have the same state** – confirmed by the convergence test,
- [ ] all tests pass in CI.

---

## Stage 0 – Setup (9 – 12 Nov)

- [x] Technical discovery reviewed by the course supervisor; feedback applied
- [x] All design decisions recorded ([`decisions.md`](decisions.md))
- [x] Repository, documentation and conventions
- [x] **0.1 Gradle skeleton** – modules `app`, `shared`, `sync`, `server`; version catalog `gradle/libs.versions.toml`. The app shows a start screen; the server (Netty) answers `GET /health` with `200 OK` ([D1](decisions.md#d1), [D12](decisions.md#d12))
  - *Verify:* `./gradlew build`, the app starts on a phone, `curl localhost:8080/health` returns `200`.
- [x] **0.2 CI** – GitHub Actions builds and tests every Pull Request ([D8](decisions.md#d8))
  - *Verify:* a test PR shows a green check.
- [x] **0.3 Spotless + ktlint** – plugin in the root build, ktlint version in the version catalog, `spotlessCheck` runs in CI ([D24](decisions.md#d24))
  - *Verify:* `./gradlew spotlessCheck` passes; a badly formatted file makes it fail.

## Stage 1 – Local board (12 – 22 Nov)

- [x] **1.1 Board model** in `shared`: `BoardState`, `Card`, operations `card.add` / `move` / `setText` / `delete`, with kotlinx.serialization
  - *Verify:* serialization round-trip tests.
- [x] **1.2 Board rules** in `shared`: `validate(state, op)` and the reducer `(BoardState, BoardOperation) → BoardState` with the card limit, position clamping and z-order ([D7](decisions.md#d7), [D23](decisions.md#d23))
  - *Verify:* `./gradlew :shared:test`.
- [x] **1.3 Board screen (display only)** – Hilt ([D4](decisions.md#d4)); ViewModel with a single `UiState` ([D3](decisions.md#d3)); `BoardRepository` with `state: StateFlow<BoardState>` and `submit(operation)` ([D28](decisions.md#d28)); fixed 1000 × 1600 board, one `graphicsLayer`, fit to screen on start ([D5](decisions.md#d5)); pan, zoom and double tap tested on a real phone right away ([D6](decisions.md#d6), [D26](decisions.md#d26))
  - *Verify:* seed cards are visible; pan, zoom and double tap work on a phone.
- [x] **1.4 Add and move cards** – tap and long-press drag become ViewModel actions and operations
  - *Verify:* on a phone the gestures do not get in each other's way, plus a ViewModel test.
- [x] **1.5 Card edit view** – tap opens a card; edit text, delete
  - *Verify:* manually on a phone.
- [x] **1.6 Card colors** – new cards rotate colors; color picker in the edit view; operation `card.setColor` ([D29](decisions.md#d29))
  - *Verify:* `./gradlew :shared:test`, a ViewModel test, manually on a phone.

In step 2.7b `BoardRepository` starts using the `SyncEngine` inside; `submit` becomes a suspend function and the ViewModel also starts the connection and shows rejections that come back from the server.

**Outcome:** the board and text cards work on one device, using the same board rules that the sync engine and the server will use.

## Stage 2 – Server and live sync (23 Nov – 6 Dec)

Logic first (2.1 – 2.3), then plumbing (2.4 – 2.7b), then resilience (2.8 – 2.10). Steps 2.1 and 2.2 contain all the reconnect logic, so the convergence test in 2.3 can cover disconnects; later steps only connect it to the network.

- [x] **2.1 `HouseRoom` in memory** – `Mutex`, dedupe, `validate` + reducer from `shared`, `seq` assignment, broadcast; catch-up on `hello` (`sync` / `snapshot`); in-memory repository ([D11](decisions.md#d11), [D19](decisions.md#d19), [D23](decisions.md#d23), [S7](decisions.md#s7))
  - *Verify:* `./gradlew :server:test`.
- [x] **2.2 `SyncEngine`** in `sync` – confirmed state + pending mutations, `Transport` interface, handling of `reject`, `hello { lastSeq }` and resending pending mutations after a reconnect ([D2](decisions.md#d2), [D10](decisions.md#d10))
  - *Verify:* `./gradlew :sync:test`.
- [x] **2.3 Convergence test, in-memory level** – several `SyncEngine` clients talk to `HouseRoom` through an in-memory transport; random operations, random disconnects, fixed seed ([D19](decisions.md#d19))
  - *Verify:* the test passes for many rounds.
- [x] **2.4 PostgreSQL** – Docker Compose (server + PostgreSQL), Flyway migration `V1__create_board_tables.sql` (house, board, card, operation; `member` comes with 2.5), Exposed repository that loads the board from `card` ([T6](decisions.md#t6), [D14](decisions.md#d14), [D32](decisions.md#d32))
  - *Verify:* `docker compose up -d`; a Testcontainers test runs the migration.
- [x] **2.5 HTTP: houses** – create a house, join with an invite code, token hashing, rate limits and input checks ([D34](decisions.md#d34)) ([protocol](protocol.md#2-http-api))
  - *Verify:* `testApplication` tests.
- [x] **2.6 WebSocket endpoint** – bearer authentication ([D17](decisions.md#d17)); connects each socket to its `HouseRoom`; a send queue per connection; incoming `clientId` and card IDs must be UUIDs, otherwise `error INVALID_MESSAGE` (the database rejects other IDs); a `HouseRoom` is removed from memory when its last phone leaves, so the server does not keep every house it has ever opened; `HouseRoomRegistry` loads one house without blocking the others (a lock per house, not one for all), and its names use `houseRoom` instead of a bare `room`
  - *Verify:* a WebSocket client test in `testApplication`; a test where one house loads slowly and another house still gets its `HouseRoom`.
- [x] **2.6b Server logs and errors** – request and error logging (`CallLogging`, never the token); every unexpected error answers `500` in the `ErrorResponse` shape
  - *Verify:* a test that forces an error gets the `ErrorResponse` body; a failed request shows up in the log.
- [x] **2.7a Create / join house in the app** – screens; token storage with DataStore + `datastore-tink`, excluded from backup ([D18](decisions.md#d18)); debug `network_security_config`
  - *Verify:* a phone creates a house, a second phone joins it with the code.
- [x] **2.7b Live board** – WebSocket transport with Ktor Client + OkHttp, ping 15 s ([D9](decisions.md#d9), [D16](decisions.md#d16)); `BoardRepository` switched to the `SyncEngine`; a simple diagnostics panel (connection state, last `seq`, pending count) to help debugging
  - *Verify:* two phones see the same changes live. **Milestone.**
- [x] **2.8 Reconnect** – backoff with jitter; close the connection 5 s after going to the background ([D16](decisions.md#d16), [T8](decisions.md#t8))
  - *Verify:* airplane mode on one phone, edits on the other, back online → same state on both.
- [x] **2.9 Room snapshot** – one row per card + `SyncMeta` ([D21](decisions.md#d21))
  - *Verify:* the app started without a network shows the last board.
- [x] **2.10 Diagnostics panel, full** – adds latency to the panel from step 2.7b
  - *Verify:* latency changes when the network is slower.

**Outcome:** two devices see the same board live and recover after a lost connection.

## Stage 3 – Collaboration (7 – 13 Dec)

- [x] **3.1 Locks on the server** – acquire, renew every 5 s, release, expire after 15 s, with tests ([S2](decisions.md#s2), [D16](decisions.md#d16))
- [x] **3.2 Lock-protected editing** – text editing and card moving in the app require a lock; after a reconnect the app takes its lock again, because the server releases the locks of a disconnected phone
- [x] **3.3 Live drag updates** every 50 ms ([T9](decisions.md#t9))
- [x] **3.4 Presence and card users** – who is online, who is using which card, from its lock ([D45](decisions.md#d45)); locks and presence in `snapshot` / `sync`; a locked card has a border with the holder's name and cannot be grabbed or opened; the edit window opens only after `lock.granted`, so a refused card never flashes open
- [x] **3.4b Live text editing** – the text of an open card is saved 0.5 s after the last keystroke, so the others see it as it is written ([D46](decisions.md#d46))
- [x] **3.5 Card in use** – refuse deleting it, with the name of the person using it ([S4](decisions.md#s4))
- [x] **3.6 Offline read-only mode** with a "No connection – view only" banner; blocks both moving and text editing ([S6](decisions.md#s6))
- [x] **3.7 Timing tuning** on real devices ([D16](decisions.md#d16))

**Outcome:** several people work on the board without overwriting each other.

## Stage 4 – Drawing and lists (14 – 23 Dec)

- [x] **4.0 Card type menu** – "+" opens a menu with Text, List and Drawing ([D47](decisions.md#d47))
- [x] **4.1 Migration** `V3__strokes_and_list_items.sql` and the `LIST` and `DRAWING` card types ([D13](decisions.md#d13), [D49](decisions.md#d49))
- [x] **4.2a Strokes on the server** – `Stroke` model, `stroke.add` with the limits on strokes, one row per stroke; the board queries split into one DAO per table, the repository keeps the transaction ([S3](decisions.md#s3), [D33](decisions.md#d33), [D50](decisions.md#d50)); a test measures the size and serialization time of a full board
- [x] **4.2b Drawing editor** – the open drawing card shows its strokes on a `Canvas` and records new ones; points closer than a few units are skipped; "Drawing" enabled in the "+" menu ([D47](decisions.md#d47))
- [x] **4.2c Live drawing** – the stroke being drawn reaches the others every 50 ms as `stroke.progress`, never stored ([T9](decisions.md#t9))
- [x] **4.2d Shared lock** – several people draw on one card at once; a light border with their names; deleting still refused ([D48](decisions.md#d48))
- [x] **4.3 Eraser** – removes whole strokes
- [x] **4.4 List card** – title; add, edit, check, delete items ([S5](decisions.md#s5)); limits on items and on the title ([D50](decisions.md#d50))
- [x] **4.5 List reordering** with fractional indexing, ties broken by ID ([D20](decisions.md#d20))
- [x] **4.6 Convergence test** extended with strokes and list items

**Outcome:** all three card types work, including concurrent editing.

## Stage 5 – Finish (28 Nov – 31 Dec)

Stage 4 finished early, so stage 5 is larger. It is split into one branch and Pull Request per part, merged one after another ([D56](decisions.md#d56)).

### Part A – Integration test (`test/sync-integration`)

- [x] **5.1 Convergence test, integration level** – `testApplication`, real WebSockets, Testcontainers PostgreSQL ([D19](decisions.md#d19), [D57](decisions.md#d57))

### Part B – Leaving the house and undo (`feat/house-and-undo`)

- [x] **5.1a Leave the house** – "Leave house" with a confirmation; the server revokes the phone's token, and the app forgets the token and the saved board and goes back to Join / Create ([D58](decisions.md#d58))
- [x] **5.1b Undo and a trash bin for deleting** – "Card deleted · Undo" in a snackbar (deletes are soft, [S4](decisions.md#s4); `card.restore`, [D59](decisions.md#d59)); while a card is dragged a trash icon appears, and dropping the card on it deletes it. The server rule from 3.5 stays the same
### Part C – Finishing touches before the cloud (`feat/finishing-touches`)

- [x] **5.2 Bug fixes** – a live stroke preview left behind when a full drawing refuses the stroke; moving the lock rules out of `HouseRoom` into their own class, as it has grown large; the flaky `SyncIntegrationTest`, where some runs saved no `SetCardTitle`, gets a fixed change of every kind at the start
- [x] **5.2a Loading** – while the phone has no board yet, a loading indicator on the fridge door instead of an empty fridge; a saved board shows at once ([D68](decisions.md#d68))
- [x] **5.2b House name** – the header shows the name of the house instead of "Fridgeboard"; the server returns it when a phone creates or joins a house ([D70](decisions.md#d70))

### Part D – Cloud (`feat/cloud`)

- [x] **5.1c Update required** – `hello` carries the protocol version; the server refuses phones older than the oldest supported one, and the app stops reconnecting and shows "A newer version of Fridgeboard is needed – update the app". New optional messages stay skipped by older apps (4.2c)
- [x] **5.1d Release build** – the server address depends on the build; the release build uses only `https` and `wss` ([D73](decisions.md#d73), [D74](decisions.md#d74))
- [x] **5.5 Cloud hosting decision** – recorded in `decisions.md` before the deployment; amends [T6](decisions.md#t6), where the demo runs on a laptop ([D75](decisions.md#d75))
- [x] **5.6 Manual deployment** – server and PostgreSQL in the cloud, set up by hand in the console first, to learn each piece ([D75](decisions.md#d75))
- [x] **5.7 Continuous deployment** – GitHub Actions builds the server image, pushes it to a registry and deploys it after every merge to `main` ([D76](decisions.md#d76))
- [x] **5.8 Infrastructure as code** – the same cloud setup described in Terraform ([D77](decisions.md#d77))
- [x] **5.9 Monitoring** – server metrics on a Grafana Cloud dashboard and an email alert when the server is down; crash reports from the app are left out ([D78](decisions.md#d78))

### Part E – UI polish and UI tests (`feat/ui-polish`)

The look is required for the defense. The first pass, a light fridge-door look, is merged ([D60](decisions.md#d60)–[D66](decisions.md#d66)); the rest comes last, before the demo.

- [x] **5.10 UI review and direction** – a warm fridge-door style with paper cards and magnets ([D60](decisions.md#d60))
- [ ] **5.11 UI polish** – done: light theme, header and footer, card editors, house entry, launcher icon and splash screen ([D60](decisions.md#d60)–[D66](decisions.md#d66)); left: dynamic color and dark mode, the list edit window with the keyboard open on long lists
- [ ] **5.12 Accessibility** – TalkBack labels, contrast, touch target sizes
- [ ] **5.13 UI and end-to-end tests** – Compose UI tests for the main screens; one or two end-to-end tests with UI Automator on an emulator against the real server from Docker Compose

### Part F – Demo (`docs/demo`)

- [ ] **5.3 Demo rehearsal** on 3 devices with the cloud server; fallback: the server on a laptop with a tunnel ([T6](decisions.md#t6))
- [ ] **5.4 README** – setup instructions, screenshots and an architecture diagram

### Part G – Review fixes (`fix/bugs-and-polish`)

Fixes from the lecturer's review of the finished project, in the order of the review. One commit per fix.

Required:

- [ ] **5.14 Join limit per phone** – behind Cloud Run the server sees Google's proxy instead of the phone, so five wrong codes from one person block joining for everyone for a minute; the limit counts each phone's address on its own ([D81](decisions.md#d81))
- [x] **5.15 Lock without an editor** – with two `MainActivity` instances the server grants a card lock but no editor opens, the lock is renewed forever and others see the card as in use ([D82](decisions.md#d82))
- [x] **5.16 Expired text lock after reconnecting** – A loses the network, B changes the same text, A comes back, takes over its expired lock and overwrites B's change ([D83](decisions.md#d83))
- [x] **5.17 Diagnostics panel in release** – the panel is in the debug build only; the release build opens it too, for example by holding the status bar ([D84](decisions.md#d84))
- [x] **5.18 App version** – the release APK still has `versionName` 0.1.0 and `versionCode` 1; both are raised with every release ([D84](decisions.md#d84))
- [x] **5.19 UI tests and accessibility labels** – cards and list checkboxes have no description; UI Automator tests for joining a house, adding and editing every kind of card, and offline mode (covers 5.12 and 5.13) ([D85](decisions.md#d85))
- [x] **5.20 Interface** – the members bar goes under the system buttons with three-button navigation (window insets); new cards cascade and almost cover the previous ones; touching a card locked by someone else shows a short message ([D86](decisions.md#d86))
- [x] **5.21 Documentation** – the README still says "stage 0 of 5" and the protocol is marked "draft"

Not required, but worth fixing:

- [x] **5.22 Retry loop after a permanent save error** – the server closes the connection and the app sends the same change again, forever ([D87](decisions.md#d87))
- [x] **5.23 Container user** – the server container runs as root ([D88](decisions.md#d88))
- [x] **5.24 Polish translation** – the app has English text only ([D89](decisions.md#d89))

If time runs short, the cloud part is cut from the end: Terraform (5.8) first, then monitoring (5.9). UI polish and the product features always stay.

**Outcome:** the finished project, ready for the defense.

---

## Stretch goals

Added in this order if there is time left. None of them is part of the MVP commitment.

1. Photos on cards ([T11](decisions.md#t11))
2. Push notifications (FCM)
3. Home screen widget (Jetpack Glance)
4. Offline editing with a persisted queue of pending mutations
5. ~~Backend deployed in the cloud~~ – moved to stage 5 (5.6)
6. User accounts
7. Additional boards for planning
8. Real-time co-editing of text (CRDT)
9. Google Play release
10. List / grid view of the board as an alternative layout
11. Changing the invite code and removing a member from a house ([D34](decisions.md#d34))
12. ~~Production logging: JSON logs, a request ID in every line (Ktor `CallId`) and metrics with alerts~~ – moved to stage 5 (5.9)
13. Eraser that removes parts of a stroke – the stroke is replaced by the pieces that are left; two people erasing parts of the same stroke at once need a rule so the erased parts do not come back ([S3](decisions.md#s3))
14. Several server instances sharing one house through Redis pub/sub
15. Web and iOS apps next to Android, for example with Kotlin Multiplatform (suggested in the lecturer's review)
