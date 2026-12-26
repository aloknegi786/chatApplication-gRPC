package com.alok.chat.service

import java.util.concurrent.ConcurrentHashMap
import org.springframework.stereotype.Component

/** The users that are connected right now, by username and by session id. */
@Component
class SessionRegistry {
  private val byUsername = ConcurrentHashMap<String, ChatSession>()
  private val byId = ConcurrentHashMap<String, ChatSession>()

  /** Returns false if the username is already connected. */
  fun add(session: ChatSession): Boolean {
    if (byUsername.putIfAbsent(session.username, session) != null) return false
    byId[session.id] = session
    return true
  }

  fun findByUsername(username: String): ChatSession? = byUsername[username]

  fun findById(sessionId: String): ChatSession? = byId[sessionId]

  fun all(): Collection<ChatSession> = byUsername.values

  fun remove(session: ChatSession) {
    if (byUsername.remove(session.username, session)) byId.remove(session.id)
  }
}
