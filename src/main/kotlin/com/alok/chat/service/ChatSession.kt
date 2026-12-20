package com.alok.chat.service

import com.alok.chat.model.ChatEvent
import kotlinx.coroutines.channels.SendChannel

class ChatSession(val username: String, private val outbox: SendChannel<ChatEvent>) {
  /** The user whose chat window this user currently has open, if any. */
  @Volatile var openWith: String? = null

  fun push(event: ChatEvent) {
    outbox.trySend(event)
  }
}
