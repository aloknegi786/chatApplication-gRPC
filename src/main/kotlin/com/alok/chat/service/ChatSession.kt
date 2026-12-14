package com.alok.chat.service

import com.alok.chat.model.ChatEvent
import kotlinx.coroutines.channels.SendChannel

enum class SessionStatus {
  IDLE,
  WAITING,
  PROMPTED,
  CHATTING,
}

class ChatSession(val username: String, private val outbox: SendChannel<ChatEvent>) {
  var status = SessionStatus.IDLE
  var peer: String? = null

  fun push(event: ChatEvent) {
    outbox.trySend(event)
  }
}
