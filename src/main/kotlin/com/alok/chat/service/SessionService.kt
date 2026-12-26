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

/** Presence: who is connected, announcing changes, and recording `last_seen`. */
@Service
class SessionService(private val registry: SessionRegistry, private val users: UserRepository) {
  private val log = LoggerFactory.getLogger(javaClass)

  /**
   * Connects [username] (registering it on first use) and tells everyone else they are online.
   * Returns null if that username is already online.
   */
  suspend fun connect(username: String, outbox: SendChannel<ChatEvent>): ChatSession? {
    val user = withContext(Dispatchers.IO) { findOrCreate(username) }
    val session = ChatSession(UUID.randomUUID().toString(), user.id!!, username, outbox)
    if (!registry.add(session)) return null
    session.push(ChatEvent.Connected(session.id))
    broadcast(ChatEvent.PresenceChanged(username, online = true, lastSeen = null), except = session)
    log.info("{} connected", username)
    return session
  }

  /**
   * Runs when a stream ends, however it ends. The caller is usually already cancelled, so the whole
   * cleanup runs as NonCancellable; otherwise resuming after the DB write would throw and skip the
   * announcement.
   */
  suspend fun disconnect(session: ChatSession) =
    withContext(NonCancellable) {
      registry.remove(session)
      val lastSeen = session.lastActivity
      withContext(Dispatchers.IO) {
        try {
          users.updateLastSeen(session.userId, lastSeen)
        } catch (e: Exception) {
          log.warn("could not record last_seen for {}", session.username, e)
        }
      }
      broadcast(ChatEvent.PresenceChanged(session.username, online = false, lastSeen = lastSeen))
      log.info("{} disconnected", session.username)
    }

  private fun findOrCreate(username: String): RegisteredUser =
    users.findByUsername(username)
      ?: try {
        users.save(RegisteredUser(username))
      } catch (e: DataIntegrityViolationException) {
        // Another connection registered the same name between our lookup and insert.
        users.findByUsername(username) ?: throw e
      }

  private fun broadcast(event: ChatEvent, except: ChatSession? = null) {
    registry.all().filter { it !== except }.forEach { it.push(event) }
  }
}
