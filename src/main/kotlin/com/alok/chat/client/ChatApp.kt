package com.alok.chat.client

import com.alok.chat.proto.DirectMessage
import com.alok.chat.proto.DirectMessageServiceGrpcKt.DirectMessageServiceCoroutineStub
import com.alok.chat.proto.MessageStatus
import com.alok.chat.proto.ReceiptServiceGrpcKt.ReceiptServiceCoroutineStub
import com.alok.chat.proto.Room
import com.alok.chat.proto.RoomMembersChanged
import com.alok.chat.proto.RoomMessage
import com.alok.chat.proto.RoomMessageServiceGrpcKt.RoomMessageServiceCoroutineStub
import com.alok.chat.proto.RoomServiceGrpcKt.RoomServiceCoroutineStub
import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.ServerEvent.EventCase
import com.alok.chat.proto.SessionServiceGrpcKt.SessionServiceCoroutineStub
import com.alok.chat.proto.UserServiceGrpcKt.UserServiceCoroutineStub
import com.alok.chat.proto.ackDeliveredRequest
import com.alok.chat.proto.connectRequest
import com.alok.chat.proto.createRoomRequest
import com.alok.chat.proto.directReceipt
import com.alok.chat.proto.getDirectHistoryRequest
import com.alok.chat.proto.getRoomHistoryRequest
import com.alok.chat.proto.leaveRoomRequest
import com.alok.chat.proto.listMyRoomsRequest
import com.alok.chat.proto.listUsersRequest
import com.alok.chat.proto.markReadRequest
import com.alok.chat.proto.receiptTarget
import com.alok.chat.proto.roomMemberRequest
import com.alok.chat.proto.roomReceipt
import com.alok.chat.proto.sendDirectMessageRequest
import com.alok.chat.proto.sendRoomMessageRequest
import io.grpc.ManagedChannel
import io.grpc.Metadata
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.stub.MetadataUtils
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val HELP =
  """
  /users                       list everyone, online or not
  /chat <user>                 open a direct chat; anything you type is sent to them
  /rooms                       list your rooms
  /room create <name> [users]  create a room and open it
  /room <name|id>              open a room; anything you type is sent to it
  /members                     members of the open room
  /add <user>  /kick <user>    add or remove a member (room admin only)
  /leave                       leave the open room
  /close                       close the open chat
  /help   /exit
  ticks on your messages: ●  saved    ●●  delivered    ●●●  read
  """
    .trimIndent()
    .lines()

class ChatApp(
  private val channel: ManagedChannel,
  private val me: String,
  private val display: Display,
) {
  private sealed interface Chat {
    data class Direct(val peer: String) : Chat

    data class InRoom(val roomId: Long) : Chat
  }

  private class Line(
    val id: Long,
    val atMs: Long,
    val who: String,
    val text: String,
    var status: MessageStatus?,
  )

  private lateinit var users: UserServiceCoroutineStub
  private lateinit var direct: DirectMessageServiceCoroutineStub
  private lateinit var roomService: RoomServiceCoroutineStub
  private lateinit var roomMessages: RoomMessageServiceCoroutineStub
  private lateinit var receipts: ReceiptServiceCoroutineStub

  private var chat: Chat? = null
  private val view = ArrayList<Line>()
  private val notices = ArrayList<String>()

  private val rooms = HashMap<Long, Room>()
  private val seenDirect = HashSet<Long>()
  private val seenRoom = HashSet<Long>()
  private val unreadDirect = HashMap<String, Int>()
  private val unreadRoom = HashMap<Long, Int>()

  private val earlyDirect = HashMap<Long, MessageStatus>()
  private val roomTicks = HashMap<Long, Pair<Long, Long>>()

  private val time = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

  @OptIn(ExperimentalCoroutinesApi::class)
  suspend fun run(lines: Channel<String>) = coroutineScope {
    val ui: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)
    val events = Channel<ServerEvent>(Channel.UNLIMITED)
    val stream = launch {
      try {
        SessionServiceCoroutineStub(channel).connect(connectRequest { username = me }).collect {
          events.send(it)
        }
        events.close()
      } catch (e: Throwable) {
        events.close(e)
      }
    }

    val first =
      try {
        events.receive()
      } catch (e: StatusException) {
        display.show(listOf("cannot connect: ${e.status.description ?: e.status.code}"))
        stream.cancel()
        return@coroutineScope
      }
    if (first.eventCase != EventCase.CONNECTED) {
      display.show(listOf("unexpected reply from the server"))
      stream.cancel()
      return@coroutineScope
    }
    val header =
      MetadataUtils.newAttachHeadersInterceptor(sessionMetadata(first.connected.sessionId))
    users = UserServiceCoroutineStub(channel).withInterceptors(header)
    direct = DirectMessageServiceCoroutineStub(channel).withInterceptors(header)
    roomService = RoomServiceCoroutineStub(channel).withInterceptors(header)
    roomMessages = RoomMessageServiceCoroutineStub(channel).withInterceptors(header)
    receipts = ReceiptServiceCoroutineStub(channel).withInterceptors(header)

    withContext(ui) {
      note("connected as $me. /help lists the commands.")
      guarded { refreshRooms() }
      render()

      val pump = launch {
        try {
          for (event in events) {
            handle(event)
            render()
          }
          note("disconnected from the server")
        } catch (e: StatusException) {
          note("connection lost: ${e.status.description ?: e.status.code}")
        }
        render()
        lines.close()
      }

      for (line in lines) {
        notices.clear()
        val keepGoing = execute(line.trim())
        render()
        if (!keepGoing) break
      }
      pump.cancel()
    }
    stream.cancel()
  }

  private suspend fun handle(event: ServerEvent) {
    when (event.eventCase) {
      EventCase.DIRECT_MESSAGE -> onDirectMessage(event.directMessage)
      EventCase.ROOM_MESSAGE -> onRoomMessage(event.roomMessage)
      EventCase.MESSAGE_STATUS_CHANGED -> {
        val e = event.messageStatusChanged
        val line = if (chat is Chat.Direct) view.firstOrNull { it.id == e.messageId } else null
        if (line != null) upgrade(line, e.status)
        else earlyDirect.merge(e.messageId, e.status) { a, b -> if (a.number >= b.number) a else b }
      }
      EventCase.ROOM_RECEIPT_UPDATED -> {
        val e = event.roomReceiptUpdated
        val (delivered, read) = roomTicks[e.roomId] ?: (0L to 0L)
        roomTicks[e.roomId] = maxOf(delivered, e.deliveredUpTo) to maxOf(read, e.readUpTo)
        if ((chat as? Chat.InRoom)?.roomId == e.roomId)
          view.forEach { applyRoomTicks(e.roomId, it) }
      }
      EventCase.ADDED_TO_ROOM -> {
        val room = event.addedToRoom.room
        rooms[room.id] = room
        note("you were added to room '${room.name}' (id ${room.id}, admin ${room.admin})")
      }
      EventCase.ROOM_MEMBERS_CHANGED -> {
        val e = event.roomMembersChanged
        rooms[e.room.id] = e.room
        val what =
          when (e.change) {
            RoomMembersChanged.Change.JOINED -> "${e.username} joined"
            RoomMembersChanged.Change.LEFT -> "${e.username} left"
            else -> "${e.username} was removed from"
          }
        note("$what room '${e.room.name}'")
      }
      EventCase.REMOVED_FROM_ROOM -> {
        val id = event.removedFromRoom.roomId
        val name = rooms.remove(id)?.name ?: id.toString()
        note("you are no longer in room '$name'")
        if ((chat as? Chat.InRoom)?.roomId == id) closeChat()
      }
      else -> {}
    }
  }

  private suspend fun onDirectMessage(m: DirectMessage) {
    if (!seenDirect.add(m.id) || m.sender == me) return
    if ((chat as? Chat.Direct)?.peer == m.sender) {
      append(Line(m.id, m.sentAtMs, m.sender, m.text, null))
      guarded { markReadDirect(listOf(m.id)) }
    } else {
      guarded { ackDeliveredDirect(listOf(m.id)) }
      unreadDirect.merge(m.sender, 1, Int::plus)
    }
  }

  private suspend fun onRoomMessage(m: RoomMessage) {
    if (!seenRoom.add(m.id) || m.sender == me) return
    if ((chat as? Chat.InRoom)?.roomId == m.roomId) {
      append(Line(m.id, m.sentAtMs, m.sender, m.text, null))
      guarded { markReadRoom(m.roomId, m.id) }
    } else {
      guarded { ackDeliveredRoom(m.roomId, m.id) }
      unreadRoom.merge(m.roomId, 1, Int::plus)
    }
  }

  private fun append(line: Line) {
    view += line
  }

  private fun upgrade(line: Line, status: MessageStatus) {
    val current = line.status ?: return
    if (status.number > current.number) line.status = status
  }

  private fun applyRoomTicks(roomId: Long, line: Line) {
    val (delivered, read) = roomTicks[roomId] ?: return
    when {
      line.id <= read -> upgrade(line, MessageStatus.READ)
      line.id <= delivered -> upgrade(line, MessageStatus.DELIVERED)
    }
  }

  private suspend fun execute(line: String): Boolean {
    if (line.isEmpty()) return true
    if (line == "/exit" || line == "/quit") return false
    if (!line.startsWith("/")) {
      guarded { sendText(line) }
      return true
    }
    val parts = line.split(Regex("\\s+"))
    val args = parts.drop(1)
    guarded {
      when (parts[0]) {
        "/help" -> HELP.forEach { note(it) }
        "/users" -> listUsers()
        "/chat" -> openDirect(args.firstOrNull() ?: usage("/chat <user>"))
        "/rooms" -> listRooms()
        "/room" -> room(args)
        "/members" -> members()
        "/add" -> changeMember(args.firstOrNull() ?: usage("/add <user>"), add = true)
        "/kick" -> changeMember(args.firstOrNull() ?: usage("/kick <user>"), add = false)
        "/leave" -> leave()
        "/close" -> closeChat()
        else -> note("unknown command ${parts[0]}; /help lists them")
      }
    }
    return true
  }

  private suspend fun listUsers() {
    val all = users.listUsers(listUsersRequest {}).usersList
    if (all.isEmpty()) note("no other users yet")
    all.forEach {
      val state = if (it.online) "online" else "offline" + lastSeen(it.lastSeenMs)
      note("  ${it.username}  $state")
    }
  }

  private suspend fun openDirect(peer: String) {
    if (peer == me) return note("you cannot chat with yourself")
    val page =
      direct.getHistory(
        getDirectHistoryRequest {
          this.peer = peer
          limit = PAGE
        },
      )
    startChat(Chat.Direct(peer))
    unreadDirect.remove(peer)
    view.addAll(page.messagesList.map(::toLine))
    markUnreadDirect(page.messagesList)
  }

  private suspend fun room(args: List<String>) {
    when (args.firstOrNull()) {
      null -> usage("/room <name|id>  or  /room create <name> [users]")
      "create" -> {
        val name = args.getOrNull(1) ?: usage("/room create <name> [users]")
        val created =
          roomService.createRoom(
            createRoomRequest {
              this.name = name
              members.addAll(args.drop(2))
            },
          )
        rooms[created.id] = created
        openRoom(created.id)
        note("created room '${created.name}' with ${created.membersList.joinToString()}")
      }
      else -> {
        refreshRooms()
        val key = args[0]
        val match =
          rooms.values.firstOrNull { it.id.toString() == key }
            ?: rooms.values
              .filter { it.name.equals(key, ignoreCase = true) }
              .let {
                if (it.size > 1) usage("several rooms are called '$key'; use the id: /room <id>")
                it.firstOrNull()
              }
            ?: return note("you are not in a room called '$key'")
        openRoom(match.id)
      }
    }
  }

  private suspend fun openRoom(roomId: Long) {
    val page =
      roomMessages.getHistory(
        getRoomHistoryRequest {
          this.roomId = roomId
          limit = PAGE
        },
      )
    startChat(Chat.InRoom(roomId))
    unreadRoom.remove(roomId)
    view.addAll(page.messagesList.map { toLine(it, roomId) })
    page.messagesList.lastOrNull()?.let { markReadRoom(roomId, it.id) }
  }

  private fun startChat(c: Chat) {
    chat = c
    view.clear()
    earlyDirect.clear()
  }

  private fun toLine(m: DirectMessage): Line {
    seenDirect.add(m.id)
    return Line(m.id, m.sentAtMs, m.sender, m.text, if (m.sender == me) m.status else null)
  }

  private fun toLine(m: RoomMessage, roomId: Long): Line {
    seenRoom.add(m.id)
    val line = Line(m.id, m.sentAtMs, m.sender, m.text, if (m.sender == me) m.status else null)
    applyRoomTicks(roomId, line)
    return line
  }

  private suspend fun markUnreadDirect(messages: List<DirectMessage>) {
    val ids = messages.filter { it.receiver == me && it.status != MessageStatus.READ }.map { it.id }
    if (ids.isNotEmpty()) markReadDirect(ids)
  }

  private suspend fun sendText(text: String) {
    when (val c = chat) {
      null -> note("open a chat first: /chat <user> or /room <name>")
      is Chat.Direct -> {
        val m =
          direct.sendMessage(
            sendDirectMessageRequest {
              receiver = c.peer
              this.text = text
            },
          )
        seenDirect.add(m.id)
        if (chat != c) return
        val line = Line(m.id, m.sentAtMs, me, text, m.status)
        append(line)
        earlyDirect.remove(m.id)?.let { upgrade(line, it) }
      }
      is Chat.InRoom -> {
        val m =
          roomMessages.sendMessage(
            sendRoomMessageRequest {
              roomId = c.roomId
              this.text = text
            },
          )
        seenRoom.add(m.id)
        if (chat != c) return
        val line = Line(m.id, m.sentAtMs, me, text, m.status)
        append(line)
        applyRoomTicks(c.roomId, line)
      }
    }
  }

  private suspend fun listRooms() {
    refreshRooms()
    if (rooms.isEmpty()) note("you are not in any rooms; /room create <name> [users]")
    rooms.values
      .sortedBy { it.id }
      .forEach {
        note("  [${it.id}] ${it.name}  admin ${it.admin}, ${it.membersCount} members")
      }
  }

  private fun members() {
    val room = openRoomOrNull() ?: return note("open a room first")
    note(
      "  ${room.name}: ${room.membersList.joinToString { if (it == room.admin) "$it (admin)" else it }}",
    )
  }

  private suspend fun changeMember(user: String, add: Boolean) {
    val room = openRoomOrNull() ?: return note("open a room first")
    val req = roomMemberRequest {
      roomId = room.id
      username = user
    }
    val updated = if (add) roomService.addMember(req) else roomService.removeMember(req)
    rooms[updated.id] = updated
    note(if (add) "added $user to '${room.name}'" else "removed $user from '${room.name}'")
  }

  private suspend fun leave() {
    val room = openRoomOrNull() ?: return note("open a room first")
    roomService.leaveRoom(leaveRoomRequest { roomId = room.id })
    rooms.remove(room.id)
    closeChat()
    note("you left '${room.name}'")
  }

  private fun closeChat() {
    chat = null
    view.clear()
  }

  // ---- calls to the server ----

  private suspend fun refreshRooms() {
    rooms.clear()
    roomService.listMyRooms(listMyRoomsRequest {}).roomsList.forEach { rooms[it.id] = it }
  }

  private suspend fun ackDeliveredDirect(ids: List<Long>) {
    receipts.ackDelivered(
      ackDeliveredRequest {
        target = receiptTarget { direct = directReceipt { messageIds.addAll(ids) } }
      },
    )
  }

  private suspend fun markReadDirect(ids: List<Long>) {
    receipts.markRead(
      markReadRequest {
        target = receiptTarget { direct = directReceipt { messageIds.addAll(ids) } }
      },
    )
  }

  private suspend fun ackDeliveredRoom(roomId: Long, upTo: Long) {
    receipts.ackDelivered(
      ackDeliveredRequest {
        target = receiptTarget {
          room = roomReceipt {
            this.roomId = roomId
            upToId = upTo
          }
        }
      },
    )
  }

  private suspend fun markReadRoom(roomId: Long, upTo: Long) {
    receipts.markRead(
      markReadRequest {
        target = receiptTarget {
          room = roomReceipt {
            this.roomId = roomId
            upToId = upTo
          }
        }
      },
    )
  }

  private fun render() {
    val cols = display.cols.coerceAtLeast(MIN_COLS)
    val noticeRows = notices.flatMap { wrap(it, cols) }
    val footer = unreadSummary()

    val frame = ArrayList<String>()
    frame += headerText().take(cols - 1)
    frame += "─".repeat(cols - 1)
    if (chat == null) {
      frame +=
        wrap("No chat open. /users lists people, /chat <user> opens one, /rooms lists rooms.", cols)
    } else {
      frame += fit(budget(noticeRows.size, footer != null))
    }
    frame += noticeRows
    footer?.let { frame += it }
    display.show(frame)
  }

  private fun budget(noticeRows: Int, footer: Boolean): Int =
    (display.rows - 2 - noticeRows - (if (footer) 1 else 0) - 2).coerceAtLeast(3)

  /** The newest messages that fit in [rowBudget] screen rows, oldest first. */
  private fun fit(rowBudget: Int): List<String> {
    val cols = display.cols.coerceAtLeast(MIN_COLS)
    val rows = ArrayDeque<String>()
    var i = view.size - 1
    while (i >= 0) {
      val wrapped = wrap(format(view[i]), cols)
      if (rows.size + wrapped.size > rowBudget && rows.isNotEmpty()) break
      wrapped.asReversed().forEach { rows.addFirst(it) }
      i--
    }
    return rows.toList()
  }

  private fun format(line: Line): String {
    val who = if (line.who == me) "you" else line.who
    val ticks = line.status?.let { "  ${ticks(it)}" } ?: ""
    return "${stamp(line.atMs)} $who: ${line.text}$ticks"
  }

  private fun headerText(): String =
    when (val c = chat) {
      null -> "chat client · $me   (/help)"
      is Chat.Direct -> "chat with ${c.peer}   (/close to leave, /help)"
      is Chat.InRoom -> {
        val room = rooms[c.roomId]
        val members =
          room?.membersList?.joinToString { if (it == room.admin) "$it (admin)" else it }
        "room '${room?.name ?: c.roomId}' · $members   (/close to leave, /help)"
      }
    }

  private fun unreadSummary(): String? {
    val parts =
      unreadDirect.entries.sortedBy { it.key }.map { "${it.key} (${it.value})" } +
        unreadRoom.entries
          .sortedBy { it.key }
          .map { "'${rooms[it.key]?.name ?: it.key}' (${it.value})" }
    return if (parts.isEmpty()) null else "unread: ${parts.joinToString(" · ")}"
  }

  private fun note(text: String) {
    text.lines().forEach { notices += it }
  }

  private fun wrap(text: String, cols: Int): List<String> =
    if (text.length < cols) listOf(text) else text.chunked(cols - 1)

  private fun openRoomOrNull(): Room? = (chat as? Chat.InRoom)?.let { rooms[it.roomId] }

  private fun usage(text: String): Nothing = throw UsageException(text)

  private class UsageException(message: String) : RuntimeException(message)

  private suspend fun guarded(block: suspend () -> Unit) {
    try {
      block()
    } catch (e: UsageException) {
      note("usage: ${e.message}")
    } catch (e: StatusException) {
      note("error: ${e.status.description ?: e.status.code}")
      if (e.status.code == Status.Code.UNAUTHENTICATED)
        note("your session is no longer valid; restart")
    }
  }

  private fun ticks(s: MessageStatus) =
    when (s) {
      MessageStatus.READ -> "●●●"
      MessageStatus.DELIVERED -> "●●"
      else -> "●"
    }

  private fun stamp(ms: Long) = time.format(Instant.ofEpochMilli(ms))

  private fun lastSeen(ms: Long) = if (ms > 0) " (last seen ${stamp(ms)})" else ""

  private companion object {
    const val PAGE = 30
    const val MIN_COLS = 20
  }
}

private fun sessionMetadata(sessionId: String) =
  Metadata().apply {
    put(Metadata.Key.of("x-session-id", Metadata.ASCII_STRING_MARSHALLER), sessionId)
  }
