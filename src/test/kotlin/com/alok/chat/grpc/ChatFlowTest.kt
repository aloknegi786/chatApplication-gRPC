package com.alok.chat.grpc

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
import com.alok.chat.repository.MessageRepository
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import io.grpc.StatusException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest

// Drives the real server over real gRPC with scripted clients, against the real Postgres.
@SpringBootTest(properties = ["spring.grpc.server.port=19092"])
class ChatFlowTest {

  @Autowired lateinit var repo: MessageRepository

  private val channel: ManagedChannel =
    ManagedChannelBuilder.forAddress("localhost", 19092).usePlaintext().build()
  private val stub = ChatServiceGrpcKt.ChatServiceCoroutineStub(channel)
  private val scope = CoroutineScope(Dispatchers.Default)

  /** A scripted user: send events, await the next event the server pushes. */
  private inner class Client(val name: String) {
    private val out = Channel<ClientEvent>(Channel.UNLIMITED)
    private val inbox = Channel<ServerEvent>(Channel.UNLIMITED)
    val job: Job = scope.launch {
      try {
        stub.connect(out.receiveAsFlow()).collect { inbox.send(it) }
      } finally {
        inbox.close()
      }
    }

    fun send(e: ClientEvent) {
      out.trySend(e)
    }

    suspend fun next(): ServerEvent = withTimeout(5_000) { inbox.receive() }

    /** Hello + wait until the server has registered us (it answers our first ListUsers). */
    suspend fun connect(): Client {
      send(clientEvent { hello = hello { username = name } })
      send(clientEvent { listUsers = listUsers {} })
      next()
      return this
    }

    suspend fun online(): List<String> {
      send(clientEvent { listUsers = listUsers {} })
      return next().onlineUsers.usernamesList
    }

    fun request(to: String) = send(clientEvent { chatRequest = chatRequest { this.to = to } })

    fun respond(accept: Boolean) = send(clientEvent { respond = respond { this.accept = accept } })

    fun say(text: String) = send(clientEvent { sendMessage = sendMessage { this.text = text } })

    fun leave() = send(clientEvent { leave = leave {} })
  }

  @BeforeEach fun clean() = repo.deleteAll()

  @AfterEach
  fun tearDown() {
    scope.cancel()
    channel.shutdownNow()
  }

  @Test
  fun `full flow - list, request, accept, chat, persisted history reloaded on next chat`() =
    runBlocking {
      val alice = Client("alice1").connect()
      val bob = Client("bob1").connect()
      assertEquals(listOf("bob1"), alice.online())

      alice.request("bob1")
      assertEquals("alice1", bob.next().incomingRequest.from)
      bob.respond(true)
      val aliceStart = alice.next().chatStarted
      val bobStart = bob.next().chatStarted
      assertEquals("bob1", aliceStart.peer)
      assertEquals("alice1", bobStart.peer)
      assertEquals(0, aliceStart.historyCount)

      alice.say("hi bob")
      assertEquals("hi bob", bob.next().chatMessage.text)
      bob.say("hi alice")
      val reply = alice.next().chatMessage
      assertEquals("hi alice", reply.text)
      assertEquals("bob1", reply.sender)
      assertEquals(2, repo.count()) // both lines were stored

      alice.leave()
      assertEquals("alice1", bob.next().peerLeft.peer)

      // Second chat, started the other way round: both users get the full history.
      bob.request("alice1")
      assertEquals("bob1", alice.next().incomingRequest.from)
      alice.respond(true)
      val history = bob.next().chatStarted.historyList.map { it.sender to it.text }
      assertEquals(listOf("alice1" to "hi bob", "bob1" to "hi alice"), history)
      assertEquals(2, alice.next().chatStarted.historyCount)
    }

  @Test
  fun `reject returns both users to idle and stores nothing`() = runBlocking {
    val a = Client("alice2").connect()
    val b = Client("bob2").connect()
    a.request("bob2")
    b.next()
    b.respond(false)
    val rejected = a.next().requestRejected
    assertEquals("bob2", rejected.peer)
    assertEquals("declined", rejected.reason)
    a.request("bob2") // free to try again
    assertEquals("alice2", b.next().incomingRequest.from)
    assertEquals(0, repo.count())
  }

  @Test
  fun `busy and offline users are rejected`() = runBlocking {
    val a = Client("alice3").connect()
    val b = Client("bob3").connect()
    val c = Client("carol3").connect()
    a.request("bob3")
    b.next() // bob3 now has a pending request
    c.request("bob3")
    assertEquals("bob3 is busy", c.next().requestRejected.reason)
    c.request("nobody")
    assertEquals("nobody is not online", c.next().requestRejected.reason)
    c.request("carol3")
    assertEquals("you cannot chat with yourself", c.next().requestRejected.reason)
  }

  @Test
  fun `disconnect mid-chat notifies the peer and removes the user from the list`() = runBlocking {
    val a = Client("alice4").connect()
    val b = Client("bob4").connect()
    a.request("bob4")
    b.next()
    b.respond(true)
    a.next()
    b.next()
    b.job.cancel() // bob's client dies without saying goodbye
    assertEquals("bob4", a.next().peerLeft.peer)
    assertEquals(emptyList(), a.online())
  }

  @Test
  fun `messages outside a chat are refused`() = runBlocking {
    val a = Client("alice5").connect()
    a.say("hello?")
    assertEquals(EventCase.NOTICE, a.next().eventCase)
    assertEquals(0, repo.count())
  }

  @Test
  fun `duplicate username is rejected and the original user is unaffected`() = runBlocking {
    val first = Client("alice6").connect()

    val e =
      assertFailsWith<StatusException> {
        stub.connect(flowOf(clientEvent { hello = hello { username = "alice6" } })).collect {}
      }
    assertEquals(Status.Code.ALREADY_EXISTS, e.status.code)

    // The original alice6 is still online and still fully working.
    val bob = Client("bob6").connect()
    assertEquals(listOf("alice6"), bob.online())
    first.request("bob6")
    assertEquals("alice6", bob.next().incomingRequest.from)
  }
}
