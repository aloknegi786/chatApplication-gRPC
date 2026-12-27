package com.alok.chat.service

import com.alok.chat.model.ChatEvent
import java.time.Instant
import kotlinx.coroutines.channels.SendChannel

class ChatSession(
  val id: String,
  val userId: Long,
  val username: String,
  private val outbox: SendChannel<ChatEvent>,
) {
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
