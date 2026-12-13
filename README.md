# Fridgeboard

**A shared, real-time board for people who live together – the fridge door, on your phone.**

Housemates, couples and families pin notes, drawings and lists to a common board. Every change appears on everyone's phone in real time, and several people can draw or edit a list at the same time.

> **Status:** version 0.8.5 – all stages of the plan are done; fixes after the review are in progress. See the [roadmap](docs/roadmap.md).

## Features

**MVP**

- Create a house and invite others with a code – no accounts needed
- A fixed-size board with pan and zoom that looks the same on every screen
- Three card types: **text**, **drawing** and **list**
- Real-time sync between devices over WebSockets
- Edit locks and live indicators showing who is editing what
- Shared drawing with an eraser; lists with checking and reordering
- Automatic reconnect and a read-only offline view
- Diagnostics panel: connection state, last change, pending changes, latency

**Concurrent editing**

| Card | Several people at once? |
|---|---|
| Text | No – locked while someone edits it |
| Drawing | Yes – strokes are independent |
| List | Yes – every item is independent |

## Tech stack

| Area | Technologies |
|---|---|
| Android app | Kotlin, Jetpack Compose, ViewModel, Hilt, Room, DataStore + Tink |
| Networking | Ktor Client (OkHttp engine), WebSockets, kotlinx.serialization |
| Server | Ktor (Netty), Exposed, Flyway |
| Database | PostgreSQL |
| Infrastructure | Docker Compose, GitHub Actions |
| Testing | JUnit, Ktor `testApplication`, Testcontainers, UI Automator |

## How it works

The server is the single authority on the order of changes. A phone shows each change immediately, sends it over a WebSocket, and the server numbers it, stores it and broadcasts it to the whole house. Phones that were offline catch up from the last change they know. A convergence test with simulated clients checks that every device always ends up with the same board as the server.

Read more in the [architecture overview](docs/architecture.md).

## Project structure

```
fridgeboard/
├── app/       Android app – screens, gestures, ViewModels, local storage
├── sync/      Sync engine – plain Kotlin, used by the app and the server tests
├── shared/    Data models, board rules and protocol messages used by the app and the server
├── server/    Ktor server – HTTP, WebSockets, locks, PostgreSQL
└── docs/      Architecture, protocol, decisions and roadmap
```

The modules are created in stage 0 – see the [roadmap](docs/roadmap.md).

## Getting started

You need JDK 17 and Docker Desktop.

Start the server and PostgreSQL. The server image uses the build from the first command, so run it again after changing the server code:

```bash
./gradlew :server:installDist
docker compose up --build -d
```

The server listens on port 8080 (`http://localhost:8080/health` returns `OK`). Run the app from Android Studio on an emulator or on devices in the same network.

The emulator reaches the server at `http://10.0.2.2:8080` with no setup. For a real phone, add the computer's address to `local.properties` and run the app again:

```properties
fridgeboard.serverUrl=http://192.168.1.20:8080
```

### Release build

The release build talks to the server on Google Cloud and is signed with your own key from environment variables (see [D73](docs/decisions.md#d73), [D80](docs/decisions.md#d80)). Set the keystore path once:

```powershell
setx FRIDGEBOARD_KEYSTORE_FILE "$HOME\keys\fridgeboard.jks"
```

Set the password only in the terminal you build from, so it is not saved anywhere:

```powershell
$env:FRIDGEBOARD_KEYSTORE_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Keystore password" -AsSecureString)).Password
./gradlew :app:assembleRelease
```

The signed app is `app/build/outputs/apk/release/app-release.apk`. The address is built into the app, so a new address needs a new build. Debug and release have different application IDs and can be installed on one phone side by side ([D74](docs/decisions.md#d74)).

To try the release build against the local server, give it a temporary `https` address with a [Cloudflare quick tunnel](https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/do-more-with-tunnels/trycloudflare/) and set `$env:FRIDGEBOARD_RELEASE_SERVER_URL` to the printed `https://….trycloudflare.com` address before building. Anyone who knows the address can reach the server, so stop the tunnel with Ctrl+C after the test:

```powershell
cloudflared tunnel --url http://localhost:8080
```

### Tests

Tests that use the database start PostgreSQL in Docker by themselves (Testcontainers), so Docker must be running:

```bash
./gradlew build
```

The UI tests drive the real debug app with [UI Automator](https://developer.android.com/training/testing/other-components/ui-automator): joining a house, adding and editing a text, drawing and list card, and the view-only board without a network. They need the local server running (see Getting started) and a phone or emulator with Android 13 or newer that reaches it. They make a new house on the server, and the app leaves the house it was in:

```bash
./gradlew :app:connectedDebugAndroidTest
```

The offline test cuts only the app off the network and gives it back at the end. If the run is stopped halfway, give the network back by hand:

```bash
adb shell cmd connectivity set-package-networking-enabled true com.fridgeboard.debug
adb shell cmd connectivity set-chain3-enabled false
```

## Documentation

| Document | Contents |
|---|---|
| [Architecture](docs/architecture.md) | System parts, data flow, sync, locks, offline mode, testing |
| [Protocol](docs/protocol.md) | HTTP endpoints and WebSocket messages with JSON examples |
| [Decisions](docs/decisions.md) | Every design decision with its reasons and rejected alternatives |
| [Roadmap](docs/roadmap.md) | Stages, tasks and stretch goals |
| [Presentation](docs/presentation/fridgeboard.pdf) | The project in 15 slides, with screenshots |
| [Technical discovery](docs/technical-discovery.pdf) | The original project proposal (in Polish) |

## About

Fridgeboard is the final project for the *Mobile Programming* course.

**Author:** Antoni Michalczak

## License

All rights reserved. The code may be viewed, but not used or redistributed without permission.
