package com.alok.chat.service

import com.alok.chat.model.ChatEvent
import java.time.Instant
import kotlinx.coroutines.channels.SendChannel

/** One connected user: their identity, the outbox their `Connect` stream drains, and activity. */
class ChatSession(
  val id: String,
  val userId: Long,
  val username: String,
  private val outbox: SendChannel<ChatEvent>,
) {
  /** When this user last made a call; written to `users.last_seen` when they disconnect. */
  @Volatile
  var lastActivity: Instant = Instant.now()
    private set

  fun touch() {
    lastActivity = Instant.now()
  }

  fun push(event: ChatEvent) {
    outbox.trySend(event)
  }
}
