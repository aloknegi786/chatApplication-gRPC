package com.alok.chat.service

import org.springframework.stereotype.Component

@Component
class SessionRegistry {
  private val sessions = HashMap<String, ChatSession>()

  fun add(session: ChatSession): Boolean =
    synchronized(this) {
      if (sessions.containsKey(session.username)) {
        false
      } else {
        sessions[session.username] = session
        true
      }
    }

  fun find(username: String): ChatSession? = synchronized(this) { sessions[username] }

  fun remove(session: ChatSession) {
    synchronized(this) { sessions.remove(session.username, session) }
  }

  fun otherUsernames(except: String): List<String> =
    synchronized(this) { sessions.keys.filter { it != except }.sorted() }
}
