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

Setup instructions will be added once the build is in place. The plan: start the server and database with Docker Compose, then run the app from Android Studio on an emulator or devices in the same network.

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
