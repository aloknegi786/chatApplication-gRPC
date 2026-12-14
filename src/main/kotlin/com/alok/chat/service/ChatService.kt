package com.alok.chat.service

import com.alok.chat.model.ChatEvent
import com.alok.chat.model.ChatMessageModel
import com.alok.chat.model.ChatMessageModel.Companion.toModel
import com.alok.chat.repository.MessageRepository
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
) {
  private val log = LoggerFactory.getLogger(javaClass)

  fun register(username: String, outbox: SendChannel<ChatEvent>): ChatSession? {
    val session = ChatSession(username, outbox)
    if (!registry.add(session)) return null
    log.info("{} connected", username)
    return session
  }

  fun disconnect(me: ChatSession) {
    synchronized(registry) {
      endInteraction(me, "disconnected")
      registry.remove(me)
    }
    log.info("{} disconnected", me.username)
  }

  fun listUsers(me: ChatSession) {
    me.push(ChatEvent.OnlineUsers(registry.otherUsernames(me.username)))
  }

  fun requestChat(me: ChatSession, to: String) =
    synchronized(registry) {
      if (me.status != SessionStatus.IDLE) {
        me.push(ChatEvent.Notice("finish your current chat or request first"))
        return@synchronized
      }
      val target = registry.find(to)
      val reason =
        when {
          to == me.username -> "you cannot chat with yourself"
          target == null -> "$to is not online"
          target.status != SessionStatus.IDLE -> "$to is busy"
          else -> null
        }
      if (reason != null || target == null) {
        me.push(ChatEvent.RequestRejected(to, reason ?: "unavailable"))
        return@synchronized
      }
      me.status = SessionStatus.WAITING
      me.peer = to
      target.status = SessionStatus.PROMPTED
      target.peer = me.username
      target.push(ChatEvent.IncomingRequest(me.username))
    }

  suspend fun respond(me: ChatSession, accept: Boolean) {
    val peer: ChatSession? =
      synchronized(registry) {
        if (me.status != SessionStatus.PROMPTED) {
          me.push(ChatEvent.Notice("you have no pending chat request"))
          return@synchronized null
        }
        val requester =
          me.peer
            ?.let { registry.find(it) }
            ?.takeIf { it.status == SessionStatus.WAITING && it.peer == me.username }
        when {
          requester == null -> {
            reset(me)
            me.push(ChatEvent.Notice("the requester is no longer online"))
            null
          }
          accept -> {
            me.status = SessionStatus.CHATTING
            requester.status = SessionStatus.CHATTING
            requester
          }
          else -> {
            reset(me)
            reset(requester)
            requester.push(ChatEvent.RequestRejected(me.username, "declined"))
            null
          }
        }
      }
    if (peer == null) return

    val history =
      withContext(Dispatchers.IO) { messages.findConversation(me.username, peer.username) }
        .map { it.toModel() }
    me.push(ChatEvent.ChatStarted(peer.username, history))
    peer.push(ChatEvent.ChatStarted(me.username, history))
  }

  suspend fun sendMessage(me: ChatSession, text: String) {
    if (text.isBlank()) return
    val peer =
      synchronized(registry) {
        if (me.status == SessionStatus.CHATTING) me.peer?.let { registry.find(it) } else null
      }
    if (peer == null) {
      me.push(ChatEvent.Notice("you are not in a chat"))
      return
    }
    // Store first, then deliver: a delivered message is always a saved message.
    val message = ChatMessageModel(me.username, peer.username, text, Instant.now())
    val saved = withContext(Dispatchers.IO) { messages.save(message.toEntity()).toModel() }
    peer.push(ChatEvent.Message(saved))
  }

  fun leave(me: ChatSession) =
    synchronized(registry) {
      if (me.status == SessionStatus.CHATTING || me.status == SessionStatus.WAITING) {
        endInteraction(me, "left")
      } else {
        me.push(ChatEvent.Notice("nothing to leave"))
      }
    }

  private fun endInteraction(me: ChatSession, reason: String) {
    val peer = me.peer?.let { registry.find(it) }?.takeIf { it.peer == me.username }
    when (me.status) {
      SessionStatus.CHATTING,
      SessionStatus.WAITING ->
        peer?.let {
          reset(it)
          it.push(ChatEvent.PeerLeft(me.username))
        }
      SessionStatus.PROMPTED ->
        peer?.let {
          reset(it)
          it.push(ChatEvent.RequestRejected(me.username, reason))
        }
      SessionStatus.IDLE -> {}
    }
    reset(me)
  }

  private fun reset(session: ChatSession) {
    session.status = SessionStatus.IDLE
    session.peer = null
  }
}
