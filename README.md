# Chat

A chat server built with Kotlin, Spring Boot and gRPC, with Postgres for users, messages and rooms. It supports direct messages and group rooms, with message ticks (saved, delivered, read) and a console client for trying it out.

## How it works

- **Identity.** A user connects with a username (no authentication). The name is registered on first use, and a name that is already online is refused. The server hands back a session id, which the client sends as `x-session-id` metadata on every other call.
- **Presence.** A user is online while their `Connect` stream is open. Nothing is pushed when someone comes online or goes offline: `/users` shows who is online, and offline users show when they were last seen.
- **Direct messages.** Any user can message any other registered user. Every message is saved first, then pushed live if the recipient is online. Messages sent while someone is offline are delivered when they next connect, and the client shows an `unread` footer.
- **Rooms.** Anyone can create a room. The creator is its admin and can add and remove members; anyone can leave. Members who stay are told when someone joins, is removed or leaves, and see it as a notice.
- **Ticks.** Your own messages show `●` saved, `●●` delivered, `●●●` read, on the same line, changing in place.
  - Direct: delivered once the recipient's client has received it, read once they have the chat open.
  - Room: delivered once **any one** other member has received it, read once **every** other member has read it.
  - A member added to a room later starts caught up, so older messages can show `●●` early. This is a known limitation.

## Services

One gRPC server on one port (9090). The services are logical groups of methods. The contract is in [`chat.proto`](src/main/proto/chat/v1/chat.proto).

| Service | Methods |
| --- | --- |
| `SessionService` | `Connect`, a server stream that pushes events (messages, receipts, room changes) |
| `UserService` | `ListUsers` |
| `DirectMessageService` | `SendMessage`, `GetHistory` |
| `ReceiptService` | `AckDelivered`, `MarkRead` (direct messages and rooms) |
| `RoomService` | `CreateRoom`, `ListMyRooms`, `AddMember`, `RemoveMember`, `LeaveRoom` |
| `RoomMessageService` | `SendMessage`, `GetHistory` |

## Requirements

- JDK 21
- Docker (for Postgres)

## Run

```bash
docker compose up -d                        # Postgres on :5432
./gradlew bootRun                           # gRPC server on :9090
./gradlew runClient --args="alice"          # in another terminal
./gradlew runClient --args="bob"            # in a third terminal
```

The client accepts an optional address: `--args="alice host:port"`. Run it from a real terminal (Terminal, iTerm, or the IDE's Terminal tab): there the screen is redrawn in place. In a console that cannot clear the screen it prints only new or changed lines.

### Client commands

| Input | Action |
| --- | --- |
| `/users` | List everyone, online or offline |
| `/chat <user>` | Open a direct chat; anything you type is sent to them |
| `/rooms` | List your rooms |
| `/room create <name> [users]` | Create a room and open it |
| `/room <name\|id>` | Open a room; anything you type is sent to it |
| `/members` | Members of the open room |
| `/add <user>`, `/kick <user>` | Add or remove a member (room admin only) |
| `/leave` | Leave the open room |
| `/close` | Close the open chat |
| `/help`, `/exit` | Help, quit |



## Demo

`/users` shows everyone who is registered and whether they are online:

![User list](docs/screenshots/users_function.png)

A direct chat between bob and alice. Bob's own messages carry ticks on the same line (`●●●` means read). Alice's messages have none:

![Direct chat](docs/screenshots/Bob%20To%20Alice.png)

A room with three members. Bob, the admin, sees `●●●` on his message once everyone has read it:

![Room chat](docs/screenshots/Room%20Chat.png)

## Structure

```
src/main/kotlin/com/alok/chat/
  grpc/        gRPC services and the session interceptor: protobuf <-> service calls
  service/     chat rules, sessions, room receipt tracking
  model/       data classes with protobuf conversion
  entity/      JPA entities (users, messages, rooms, participants, group messages)
  repository/  Spring Data repositories
  client/      console client (JLine)
src/main/proto/                  gRPC contract
src/main/resources/db/migration/ Flyway migrations V1-V5
```

## Future work

- Token-based authentication. Today anyone can connect as any username that is not already online.

## Configuration

Database settings are in `src/main/resources/application.properties` and match `compose.yaml` (`chat` / `chat` / `chat` on `localhost:5432`). These are local development defaults only.
