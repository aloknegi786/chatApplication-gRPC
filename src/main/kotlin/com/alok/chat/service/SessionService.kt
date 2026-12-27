package com.alok.chat.service

import com.alok.chat.entity.RegisteredUser
import com.alok.chat.model.ChatEvent
import com.alok.chat.repository.UserRepository
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service

@Service
class SessionService(
  private val registry: SessionRegistry,
  private val users: UserRepository,
  private val directMessages: DirectMessageService,
  private val roomMessages: RoomMessageService,
) {
  private val log = LoggerFactory.getLogger(javaClass)

  suspend fun connect(username: String, outbox: SendChannel<ChatEvent>): ChatSession? {
    val user = withContext(Dispatchers.IO) { findOrCreate(username) }
    val session = ChatSession(UUID.randomUUID().toString(), user.id!!, username, outbox)
    if (!registry.add(session)) return null
    session.push(ChatEvent.Connected(session.id))

    // Registered first, so nothing sent from now on is missed. A message sent right now can show up
    // both live and here; clients de-duplicate by id.
    directMessages.undelivered(session).forEach {
      session.push(ChatEvent.DirectMessageReceived(it))
    }
    roomMessages.undelivered(session).forEach { session.push(ChatEvent.RoomMessageReceived(it)) }
    log.info("{} connected", username)
    return session
  }

  suspend fun disconnect(session: ChatSession) =
    withContext(NonCancellable) {
      val lastSeen = session.lastActivity

      withContext(Dispatchers.IO) {
        try {
          users.updateLastSeen(session.userId, lastSeen)
        } catch (e: Exception) {
          log.warn("could not record last_seen for {}", session.username, e)
        }
      }
      registry.remove(session)
      log.info("{} disconnected", session.username)
    }

  private fun findOrCreate(username: String): RegisteredUser =
    users.findByUsername(username)
      ?: try {
        users.save(RegisteredUser(username))
      } catch (e: DataIntegrityViolationException) {
        users.findByUsername(username) ?: throw e
      }
}
