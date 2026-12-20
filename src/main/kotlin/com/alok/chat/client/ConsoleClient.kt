package com.alok.chat.client

import com.alok.chat.proto.ChatMessage
import com.alok.chat.proto.ChatServiceGrpcKt
import com.alok.chat.proto.ClientEvent
import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.ServerEvent.EventCase
import com.alok.chat.proto.clientEvent
import com.alok.chat.proto.closeChat
import com.alok.chat.proto.hello
import com.alok.chat.proto.listUsers
import com.alok.chat.proto.openChat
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

class ConsoleClient(
  private val me: String,
  private val stub: ChatServiceGrpcKt.ChatServiceCoroutineStub,
) {

  /** The user whose chat window is open, or empty when on the menu. */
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
    printMenu()
    try {
      stub.connect(outgoing.receiveAsFlow()).collect { render(it) }
      println("Disconnected.")
    } catch (e: StatusException) {
      println("Connection lost: ${e.status.code} ${e.status.description.orEmpty()}")
    }
  }

  private fun handleLine(line: String) {
    if (line.isEmpty()) return
    if (peer.isNotEmpty()) {
      if (line == "/back") {
        outgoing.trySend(clientEvent { closeChat = closeChat {} })
        peer = ""
        printMenu()
      } else {
        outgoing.trySend(clientEvent { sendMessage = sendMessage { text = line } })
      }
      return
    }
    val parts = line.split(Regex("\\s+"), limit = 2)
    when (parts[0].lowercase()) {
      "1",
      "list" -> outgoing.trySend(clientEvent { listUsers = listUsers {} })
      "2",
      "chat" -> {
        val target = parts.getOrNull(1)?.trim().orEmpty()
        if (target.isEmpty()) println("usage: 2 <username>")
        else outgoing.trySend(clientEvent { openChat = openChat { this.peer = target } })
      }
      else -> printMenu()
    }
  }

  private fun render(event: ServerEvent) {
    when (event.eventCase) {
      EventCase.USER_LIST -> {
        val users = event.userList.usersList
        if (users.isEmpty()) println("No other users yet.")
        else
          users.forEach {
            println("  ${it.username}  ${if (it.online) "(online)" else "(offline)"}")
          }
      }
      EventCase.CHAT_OPENED -> {
        peer = event.chatOpened.peer
        println("\n===== Chat with $peer =====")
        val history = event.chatOpened.historyList
        if (history.isEmpty()) println("(no previous messages)")
        else history.forEach { println(format(it)) }
        println("----- type to send, /back to close the chat -----")
      }
      EventCase.CHAT_MESSAGE -> println(format(event.chatMessage))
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
    println("Menu:  1 = list users   2 <name> = open chat with a user   /exit = quit")
}
