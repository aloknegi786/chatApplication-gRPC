package com.alok.chat.grpc

import com.alok.chat.proto.ChatServiceGrpcKt
import com.alok.chat.proto.ClientEvent
import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.clientEvent
import com.alok.chat.proto.closeChat
import com.alok.chat.proto.hello
import com.alok.chat.proto.listUsers
import com.alok.chat.proto.openChat
import com.alok.chat.proto.sendMessage
import com.alok.chat.repository.MessageRepository
import com.alok.chat.repository.UserRepository
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import io.grpc.StatusException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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
  @Autowired lateinit var users: UserRepository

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

    /** Everyone else, as name to online. */
    suspend fun users(): Map<String, Boolean> {
      send(clientEvent { listUsers = listUsers {} })
      return next().userList.usersList.associate { it.username to it.online }
    }

    /** Opens the chat window and returns the history the server sent back. */
    suspend fun open(peer: String): List<Pair<String, String>> {
      send(clientEvent { openChat = openChat { this.peer = peer } })
      val opened = next().chatOpened
      assertEquals(peer, opened.peer)
      return opened.historyList.map { it.sender to it.text }
    }

    fun say(text: String) = send(clientEvent { sendMessage = sendMessage { this.text = text } })

    fun close() = send(clientEvent { closeChat = closeChat {} })
  }

  /** `say` is fire-and-forget, so wait until the server has stored [n] messages. */
  private suspend fun awaitStored(n: Long) =
    withTimeout(5_000) {
      while (repo.count() != n) delay(20)
    }

  @BeforeEach
  fun clean() {
    repo.deleteAll()
    users.deleteAll()
  }

  @AfterEach
  fun tearDown() {
    scope.cancel()
    channel.shutdownNow()
  }

  @Test
  fun `message is stored and shown live only when both have the chat open`() = runBlocking {
    val alice = Client("alice1").connect()
    val bob = Client("bob1").connect()
    assertEquals(emptyList(), alice.open("bob1"))
    assertEquals(emptyList(), bob.open("alice1"))

    alice.say("hi bob")
    assertEquals("hi bob", bob.next().chatMessage.text)
    bob.say("hi alice")
    val reply = alice.next().chatMessage
    assertEquals("hi alice", reply.text)
    assertEquals("bob1", reply.sender)
    assertEquals(2, repo.count())
  }

  @Test
  fun `message to a user without the chat open is stored, not pushed, and in history later`() =
    runBlocking {
      val alice = Client("alice2").connect()
      val bob = Client("bob2").connect()
      alice.open("bob2")
      alice.say("are you there?") // bob is online but has no window open
      alice.say("hello?")
      awaitStored(2)
      assertEquals(
        listOf("alice2" to "are you there?", "alice2" to "hello?"),
        bob.open("alice2"), // the very first event bob receives is the history, no live push
      )

      // A window open on someone else does not count either.
      val carol = Client("carol2").connect()
      carol.open("bob2")
      alice.say("one more")
      carol.say("hey bob") // proves carol's window is open and bob's still points at alice
      assertEquals("one more", bob.next().chatMessage.text)
      awaitStored(4)
    }

  @Test
  fun `closing the chat window stops live delivery`() = runBlocking {
    val alice = Client("alice3").connect()
    val bob = Client("bob3").connect()
    alice.open("bob3")
    bob.open("alice3")
    bob.close()
    alice.say("while you were away")
    awaitStored(1)
    assertEquals(listOf("alice3" to "while you were away"), bob.open("alice3"))
  }

  @Test
  fun `offline registered user can be messaged and sees it on return`() = runBlocking {
    val carol = Client("carol4").connect()
    carol.job.cancel() // carol leaves; she stays registered
    val alice = Client("alice4").connect()
    alice.open("carol4")
    alice.say("see you later")
    awaitStored(1)

    val back = Client("carol4").connect()
    assertEquals(listOf("alice4" to "see you later"), back.open("alice4"))
  }

  @Test
  fun `list shows all registered users with their online status`() = runBlocking {
    val alice = Client("alice5").connect()
    val bob = Client("bob5").connect()
    val carol = Client("carol5").connect()
    carol.job.cancel()
    withTimeout(5_000) {
      while (alice.users()["carol5"] != false) delay(50)
    }
    assertEquals(mapOf("bob5" to true, "carol5" to false), alice.users())
    assertTrue(bob.users().containsKey("alice5"))
  }

  @Test
  fun `unknown users and yourself cannot be chatted with`() = runBlocking {
    val a = Client("alice6").connect()
    a.send(clientEvent { openChat = openChat { peer = "nobody" } })
    assertEquals("user 'nobody' does not exist", a.next().notice.text)
    a.send(clientEvent { openChat = openChat { peer = "alice6" } })
    assertEquals("you cannot chat with yourself", a.next().notice.text)
    a.say("hello?")
    assertEquals("open a chat first", a.next().notice.text)
    assertEquals(0, repo.count())
  }

  @Test
  fun `duplicate username is rejected and the original user is unaffected`() = runBlocking {
    val first = Client("alice7").connect()

    val e =
      assertFailsWith<StatusException> {
        stub.connect(flowOf(clientEvent { hello = hello { username = "alice7" } })).collect {}
      }
    assertEquals(Status.Code.ALREADY_EXISTS, e.status.code)

    val bob = Client("bob7").connect()
    assertEquals(mapOf("alice7" to true), bob.users())
    assertEquals(mapOf("bob7" to true), first.users())
  }
}
