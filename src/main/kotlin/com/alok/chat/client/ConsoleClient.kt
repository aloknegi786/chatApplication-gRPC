package com.alok.chat.client

import com.alok.chat.proto.ChatMessage
import com.alok.chat.proto.ChatServiceGrpcKt
import com.alok.chat.proto.ClientEvent
import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.ServerEvent.EventCase
import com.alok.chat.proto.chatRequest
import com.alok.chat.proto.clientEvent
import com.alok.chat.proto.hello
import com.alok.chat.proto.leave
import com.alok.chat.proto.listUsers
import com.alok.chat.proto.respond
import com.alok.chat.proto.sendMessage
import io.grpc.ManagedChannelBuilder
import io.grpc.StatusException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking

fun main(args: Array<String>): Unit = runBlocking {
  val username = args.getOrNull(0)?.trim().orEmpty()
  if (username.isBlank()) {
    println("usage: ./gradlew runClient --args=\"<username> [host:port]\"")
    return@runBlocking
  }
  val (host, port) =
    (args.getOrNull(1) ?: "localhost:9090").split(":").let { it[0] to it[1].toInt() }

  val channel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build()
  try {
    ConsoleClient(username, ChatServiceGrpcKt.ChatServiceCoroutineStub(channel)).run()
  } finally {
    channel.shutdown().awaitTermination(2, TimeUnit.SECONDS)
  }
}

private enum class State {
  IDLE,
  WAITING,
  PROMPTED,
  CHATTING,
}

class ConsoleClient(
  private val me: String,
  private val stub: ChatServiceGrpcKt.ChatServiceCoroutineStub,
) {

  @Volatile private var state = State.IDLE
  @Volatile private var peer = ""

  private val outgoing = Channel<ClientEvent>(Channel.UNLIMITED)
  private val timeFormat = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

  suspend fun run() {
    outgoing.trySend(clientEvent { hello = hello { username = me } })

    thread(isDaemon = true, name = "stdin") {
      while (true) {
        val line = readlnOrNull() ?: break
        if (line.trim() == "/exit") break
        handleLine(line.trim())
      }
      outgoing.close()
    }

    println("Connecting as '$me'...")
    try {
      stub.connect(outgoing.receiveAsFlow()).collect { render(it) }
      println("Disconnected.")
    } catch (e: StatusException) {
      println("Connection lost: ${e.status.code} ${e.status.description.orEmpty()}")
    }
  }

  private fun handleLine(line: String) {
    if (line.isEmpty()) return
    when (state) {
      State.IDLE -> idleCommand(line)
      State.WAITING ->
        if (line == "/leave") {
          outgoing.trySend(clientEvent { leave = leave {} })
          state = State.IDLE
          println("Request cancelled.")
          printMenu()
        } else println("Waiting for $peer to answer... (/leave to cancel)")
      State.PROMPTED ->
        when (line.lowercase()) {
          "y",
          "yes" -> outgoing.trySend(clientEvent { respond = respond { accept = true } })
          "n",
          "no" -> {
            outgoing.trySend(clientEvent { respond = respond { accept = false } })
            state = State.IDLE
            printMenu()
          }
          else -> println("$peer wants to chat. Accept? (y/n)")
        }
      State.CHATTING ->
        if (line == "/leave") {
          outgoing.trySend(clientEvent { leave = leave {} })
          state = State.IDLE
          println("You left the chat.")
          printMenu()
        } else outgoing.trySend(clientEvent { sendMessage = sendMessage { text = line } })
    }
  }

  private fun idleCommand(line: String) {
    val parts = line.split(Regex("\\s+"), limit = 2)
    when (parts[0].lowercase()) {
      "1",
      "list" -> outgoing.trySend(clientEvent { listUsers = listUsers {} })
      "2",
      "chat" -> {
        val target = parts.getOrNull(1)?.trim().orEmpty()
        if (target.isEmpty()) {
          println("usage: 2 <username>")
        } else {
          state = State.WAITING
          peer = target
          outgoing.trySend(clientEvent { chatRequest = chatRequest { to = target } })
          println("Chat request sent to $target. Waiting for an answer...")
        }
      }
      else -> printMenu()
    }
  }

  private fun render(event: ServerEvent) {
    when (event.eventCase) {
      EventCase.ONLINE_USERS -> {
        val users = event.onlineUsers.usernamesList
        println(
          if (users.isEmpty()) "No one else is online." else "Online: ${users.joinToString(", ")}",
        )
      }
      EventCase.INCOMING_REQUEST -> {
        state = State.PROMPTED
        peer = event.incomingRequest.from
        println("\n>> ${event.incomingRequest.from} wants to chat with you. Accept? (y/n)")
      }
      EventCase.REQUEST_REJECTED -> {
        state = State.IDLE
        println(
          "Chat with ${event.requestRejected.peer} not started: ${event.requestRejected.reason}",
        )
        printMenu()
      }
      EventCase.CHAT_STARTED -> {
        state = State.CHATTING
        peer = event.chatStarted.peer
        println("\n===== Chat with $peer =====")
        val history = event.chatStarted.historyList
        if (history.isEmpty()) println("(no previous messages)")
        else history.forEach { println(format(it)) }
        println("----- type to send, /leave to end the chat -----")
      }
      EventCase.CHAT_MESSAGE -> println(format(event.chatMessage))
      EventCase.PEER_LEFT -> {
        state = State.IDLE
        println("\n${event.peerLeft.peer} left the chat.")
        printMenu()
      }
      EventCase.NOTICE -> println("[server] ${event.notice.text}")
      EventCase.EVENT_NOT_SET,
      null -> {}
    }
  }

  private fun format(m: ChatMessage): String {
    val who = if (m.sender == me) "you" else m.sender
    return "[${timeFormat.format(Instant.ofEpochMilli(m.sentAtMs))}] $who: ${m.text}"
  }

  private fun printMenu() =
    println("Menu:  1 = list online users   2 <name> = chat with a user   /exit = quit")
}
