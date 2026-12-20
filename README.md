# Chat

A direct-message chat server built with Kotlin, Spring Boot and gRPC, with Postgres for users and message history. It includes a console client for trying it out.

## How it works

1. A user connects with a username (no authentication). The name is registered on first use, and a name that is already online is rejected.
2. They list all registered users, each marked online or offline.
3. They open a chat with any user by typing that username. No permission is needed.
4. Every message is saved to the database first. It is shown live only if the recipient is online with the chat for the sender open. Otherwise they see it in the history the next time they open that chat.

Opening a chat with an unknown user, or with yourself, is refused.

All communication goes over a single bidirectional gRPC stream per user (`ChatService.Connect`). The contract is in [`chat.proto`](src/main/proto/chat/v1/chat.proto).

## Requirements

- JDK 21
- Docker (for Postgres)

## Run

```bash
docker compose up -d                        # Postgres on :5432
./gradlew bootRun                           # gRPC server on :9090
./gradlew runClient --args="Test1"          # in another terminal
./gradlew runClient --args="Test2"          # in a third terminal
```

The client accepts an optional address: `--args="Test1 host:port"`.

### Client commands

| Where | Input | Action |
| --- | --- | --- |
| Menu | `1` or `list` | List all users with online status |
| Menu | `2 <username>` or `chat <username>` | Open a chat with that user |
| In a chat | any text | Send a message |
| In a chat | `/back` | Close the chat and return to the menu |
| Anywhere | `/exit` | Quit |

## Demo

Server:

![Server running](docs/screenshots/server.png)

Test1 and Test2 chatting. When Test1 opens the chat with Test2, the earlier messages ("Hi", "hello") are loaded from the database. New messages then arrive live on both sides. The user list shows every registered user with an online/offline marker.

![Test1's client](docs/screenshots/client1.png)

![Test2's client](docs/screenshots/client2.png)

Database: the `users` and `messages` tables, and the stored rows.

![Database tables and rows](docs/screenshots/db.png)

## Boot up the db

```bash
docker compose up -d
```

## Structure

```
src/main/kotlin/com/alok/chat/
  grpc/        gRPC endpoint: protobuf <-> service events
  service/     chat rules, connected sessions, which chat each user has open
  model/       data classes with protobuf conversion
  entity/      JPA entities (users, messages)
  repository/  Spring Data repositories
  client/      console client
src/main/proto/                  gRPC contract
```

## Future work

- Token-based authentication. Today anyone can connect as any username that is not already online.
- Unread-message indicators, so a user can see which chats have new messages. At the moment a message sent to a user without that chat open is only seen in the history later.

## Configuration

Database settings are in `src/main/resources/application.properties` and match `compose.yaml` (`chat` / `chat` / `chat` on `localhost:5432`). These are local development defaults only.
