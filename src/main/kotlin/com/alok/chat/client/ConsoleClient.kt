package com.alok.chat.client

import io.grpc.ManagedChannelBuilder
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import org.jline.reader.EndOfFileException
import org.jline.reader.LineReaderBuilder
import org.jline.reader.UserInterruptException
import org.jline.terminal.TerminalBuilder

fun main(args: Array<String>): Unit = runBlocking {
  val username = args.getOrNull(0)?.trim().orEmpty()
  if (username.isBlank()) {
    println("usage: ./gradlew runClient --args=\"<username> [host:port]\"")
    return@runBlocking
  }
  val (host, port) =
    (args.getOrNull(1) ?: "localhost:9090").split(":").let { it[0] to it[1].toInt() }

  val terminal = TerminalBuilder.builder().system(true).build()
  val reader = LineReaderBuilder.builder().terminal(terminal).build()

  val lines = Channel<String>(Channel.UNLIMITED)
  thread(isDaemon = true, name = "input") {
    try {
      while (true) lines.trySend(reader.readLine("> "))
    } catch (_: EndOfFileException) {} catch (_: UserInterruptException) {} finally {
      lines.close()
    }
  }

  val channel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build()
  try {
    ChatApp(channel, username, JLineDisplay(terminal, reader)).run(lines)
  } finally {
    channel.shutdown().awaitTermination(2, TimeUnit.SECONDS)
    terminal.close()
  }
}
