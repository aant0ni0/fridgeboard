# Fridgeboard

**A shared, real-time board for people who live together – the fridge door, on your phone.**

Housemates, couples and families pin notes, drawings and lists to a common board. Every change appears on everyone's phone in real time, and several people can draw or edit a list at the same time.

> **Status:** in development – stage 0 of 5. See the [roadmap](docs/roadmap.md).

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
| Testing | JUnit, Ktor `testApplication`, Testcontainers |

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

Tests that use the database start PostgreSQL in Docker by themselves (Testcontainers), so Docker must be running:

```bash
./gradlew build
```

## Documentation

| Document | Contents |
|---|---|
| [Architecture](docs/architecture.md) | System parts, data flow, sync, locks, offline mode, testing |
| [Protocol](docs/protocol.md) | HTTP endpoints and WebSocket messages with JSON examples |
| [Decisions](docs/decisions.md) | Every design decision with its reasons and rejected alternatives |
| [Roadmap](docs/roadmap.md) | Stages, tasks and stretch goals |
| [Technical discovery](docs/technical-discovery.pdf) | The original project proposal (in Polish) |

## About

Fridgeboard is the final project for the *Mobile Programming* course.

**Author:** Antoni Michalczak

## License

All rights reserved. The code may be viewed, but not used or redistributed without permission.
