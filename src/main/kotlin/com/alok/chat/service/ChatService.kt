package com.alok.chat.service

import com.alok.chat.entity.RegisteredUser
import com.alok.chat.model.ChatEvent
import com.alok.chat.model.ChatMessageModel
import com.alok.chat.model.ChatMessageModel.Companion.toModel
import com.alok.chat.model.UserStatus
import com.alok.chat.repository.MessageRepository
import com.alok.chat.repository.UserRepository
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class ChatService(
  private val registry: SessionRegistry,
  private val messages: MessageRepository,
  private val users: UserRepository,
) {
  private val log = LoggerFactory.getLogger(javaClass)

  /** Connects [username] (registering it on first use). Returns null if it is already online. */
  suspend fun register(username: String, outbox: SendChannel<ChatEvent>): ChatSession? {
    val session = ChatSession(username, outbox)
    if (!registry.add(session)) return null
    try {
      withContext(Dispatchers.IO) {
        if (!users.existsById(username)) users.save(RegisteredUser(username))
      }
    } catch (e: Exception) {
      registry.remove(session)
      throw e
    }
    log.info("{} connected", username)
    return session
  }

  fun disconnect(me: ChatSession) {
    registry.remove(me)
    log.info("{} disconnected", me.username)
  }

  /** Every registered user except the caller, with whether they are online. */
  suspend fun listUsers(me: ChatSession) {
    val all = withContext(Dispatchers.IO) { users.findAllByOrderByUsernameAsc() }
    me.push(
      ChatEvent.UserList(
        all
          .filter { it.username != me.username }
          .map { UserStatus(it.username, registry.find(it.username) != null) },
      ),
    )
  }

  /** Opens the chat window with [peer] and replies with the stored history. */
  suspend fun openChat(me: ChatSession, peer: String) {
    val problem =
      when {
        peer.isBlank() -> "usage: open a chat with a username"
        peer == me.username -> "you cannot chat with yourself"
        !withContext(Dispatchers.IO) { users.existsById(peer) } -> "user '$peer' does not exist"
        else -> null
      }
    if (problem != null) {
      me.push(ChatEvent.Notice(problem))
      return
    }
    // Mark the window open before reading history: a message arriving in between may show up
    // twice, but is never lost.
    me.openWith = peer
    val history =
      withContext(Dispatchers.IO) { messages.findConversation(me.username, peer) }
        .map { it.toModel() }
    me.push(ChatEvent.ChatOpened(peer, history))
  }

  /**
   * Stores the message, then pushes it to the recipient only if they are online with the chat
   * window for the sender open. Otherwise they see it in the history when they open the chat.
   */
  suspend fun sendMessage(me: ChatSession, text: String) {
    if (text.isBlank()) return
    val peer = me.openWith
    if (peer == null) {
      me.push(ChatEvent.Notice("open a chat first"))
      return
    }
    val message = ChatMessageModel(me.username, peer, text, Instant.now())
    val saved = withContext(Dispatchers.IO) { messages.save(message.toEntity()).toModel() }
    registry.find(peer)?.takeIf { it.openWith == me.username }?.push(ChatEvent.Message(saved))
  }

  fun closeChat(me: ChatSession) {
    if (me.openWith == null) {
      me.push(ChatEvent.Notice("no chat is open"))
    } else {
      me.openWith = null
    }
  }
}
