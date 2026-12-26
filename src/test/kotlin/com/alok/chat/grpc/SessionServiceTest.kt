package com.alok.chat.grpc

import com.alok.chat.proto.ListUsersRequest
import com.alok.chat.proto.ListUsersResponse
import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.ServerEvent.EventCase
import com.alok.chat.proto.SessionServiceGrpcKt
import com.alok.chat.proto.UserServiceGrpcKt
import com.alok.chat.proto.connectRequest
import com.alok.chat.proto.listUsersRequest
import com.alok.chat.proto.listUsersResponse
import com.alok.chat.proto.userInfo
import com.alok.chat.repository.UserRepository
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.Metadata
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.stub.MetadataUtils
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean

// Drives the real server over real gRPC against the real Postgres.
@SpringBootTest(properties = ["spring.grpc.server.port=19092"])
class SessionServiceTest {

  /**
   * UserService is not implemented yet, so this stand-in answers ListUsers with the name of the
   * caller the interceptor resolved. It lets us observe the interceptor end to end.
   */
  @TestConfiguration
  class WhoAmI {
    @Bean
    fun whoAmI() =
      object : UserServiceGrpcKt.UserServiceCoroutineImplBase() {
        override suspend fun listUsers(request: ListUsersRequest): ListUsersResponse =
          listUsersResponse {
            users.add(userInfo { username = currentSession().username })
          }
      }
  }

  @Autowired lateinit var users: UserRepository

  private val channel: ManagedChannel =
    ManagedChannelBuilder.forAddress("localhost", 19092).usePlaintext().build()
  private val sessions = SessionServiceGrpcKt.SessionServiceCoroutineStub(channel)
  private val scope = CoroutineScope(Dispatchers.Default)

  /** A connected user: the Connect stream's events land in [inbox]; [close] drops the stream. */
  private inner class Client(val name: String) {
    val inbox = Channel<ServerEvent>(Channel.UNLIMITED)
    lateinit var sessionId: String
    private val job: Job = scope.launch {
      try {
        sessions.connect(connectRequest { username = name }).collect { inbox.send(it) }
        inbox.close()
      } catch (e: Throwable) {
        inbox.close(e)
      }
    }

    suspend fun next(): ServerEvent = withTimeout(5_000) { inbox.receive() }

    suspend fun connect(): Client {
      val first = next()
      assertEquals(EventCase.CONNECTED, first.eventCase)
      sessionId = first.connected.sessionId
      return this
    }

    fun close() = job.cancel()

    fun whoAmI(): String = runBlocking {
      val users =
        UserServiceGrpcKt.UserServiceCoroutineStub(channel).withInterceptors(session(sessionId))
      users.listUsers(listUsersRequest {}).usersList.single().username
    }
  }

  private fun session(id: String) =
    MetadataUtils.newAttachHeadersInterceptor(
      Metadata().apply {
        put(Metadata.Key.of("x-session-id", Metadata.ASCII_STRING_MARSHALLER), id)
      },
    )

  @BeforeEach
  fun clean() {
    users.deleteAll()
  }

  @AfterEach
  fun tearDown() {
    scope.cancel()
    channel.shutdownNow()
  }

  @Test
  fun `connect registers the user and the first event carries a session id`() = runBlocking {
    val alice = Client("alice").connect()
    assertTrue(alice.sessionId.isNotBlank())
    assertNotNull(users.findByUsername("alice"))
    alice.close()
  }

  @Test
  fun `a username that is already online is rejected`() = runBlocking {
    val alice = Client("alice").connect()
    val dup = Client("alice")
    val e = assertFailsWith<StatusException> { dup.next() }
    assertEquals(Status.Code.ALREADY_EXISTS, e.status.code)
    alice.close()
  }

  @Test
  fun `a blank username is rejected`() = runBlocking {
    val e = assertFailsWith<StatusException> { Client("  ").next() }
    assertEquals(Status.Code.INVALID_ARGUMENT, e.status.code)
  }

  @Test
  fun `calls without a known session id are rejected`() = runBlocking {
    val stub = UserServiceGrpcKt.UserServiceCoroutineStub(channel)
    val none = assertFailsWith<StatusException> { stub.listUsers(listUsersRequest {}) }
    assertEquals(Status.Code.UNAUTHENTICATED, none.status.code)
    val bogus =
      assertFailsWith<StatusException> {
        stub.withInterceptors(session("not-a-session")).listUsers(listUsersRequest {})
      }
    assertEquals(Status.Code.UNAUTHENTICATED, bogus.status.code)
  }

  @Test
  fun `the interceptor resolves each caller from their own session id`() = runBlocking {
    val alice = Client("alice").connect()
    val bob = Client("bob").connect()
    assertEquals("alice", alice.whoAmI())
    assertEquals("bob", bob.whoAmI())
    alice.close()
    bob.close()
  }

  @Test
  fun `others see a user go online and offline with last_seen recorded`() = runBlocking {
    val alice = Client("alice").connect()
    val bob = Client("bob").connect()

    val online = alice.next()
    assertEquals(EventCase.PRESENCE_CHANGED, online.eventCase)
    assertEquals("bob", online.presenceChanged.username)
    assertTrue(online.presenceChanged.online)
    assertEquals(0, online.presenceChanged.lastSeenMs)

    bob.close()
    val offline = alice.next()
    assertEquals("bob", offline.presenceChanged.username)
    assertTrue(!offline.presenceChanged.online)
    assertTrue(offline.presenceChanged.lastSeenMs > 0)

    // The disconnect also persisted it.
    withTimeout(5_000) { while (users.findByUsername("bob")?.lastSeen == null) delay(20) }
    assertNull(users.findByUsername("alice")?.lastSeen)
    alice.close()
  }

  @Test
  fun `a session id stops working once its stream is closed`() = runBlocking {
    val alice = Client("alice").connect()
    val id = alice.sessionId
    alice.close()
    withTimeout(5_000) {
      while (true) {
        val code = runCatching {
          UserServiceGrpcKt.UserServiceCoroutineStub(channel)
            .withInterceptors(session(id))
            .listUsers(listUsersRequest {})
        }
          .exceptionOrNull()
          .let { (it as? StatusException)?.status?.code }
        if (code == Status.Code.UNAUTHENTICATED) break
        delay(20)
      }
    }
  }
}
