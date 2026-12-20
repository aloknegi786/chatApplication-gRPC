package com.alok.chat.service

import java.util.concurrent.ConcurrentHashMap
import org.springframework.stereotype.Component

/** The users that are connected right now. */
@Component
class SessionRegistry {
  private val sessions = ConcurrentHashMap<String, ChatSession>()

  /** Returns false if the username is already connected. */
  fun add(session: ChatSession): Boolean = sessions.putIfAbsent(session.username, session) == null

  fun find(username: String): ChatSession? = sessions[username]

  fun remove(session: ChatSession) {
    sessions.remove(session.username, session)
  }
}
