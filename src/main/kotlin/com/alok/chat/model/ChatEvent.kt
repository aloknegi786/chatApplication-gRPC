package com.alok.chat.model

import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.chatStarted
import com.alok.chat.proto.incomingRequest
import com.alok.chat.proto.notice
import com.alok.chat.proto.onlineUsers
import com.alok.chat.proto.peerLeft
import com.alok.chat.proto.requestRejected
import com.alok.chat.proto.serverEvent

sealed interface ChatEvent {
  fun toProto(): ServerEvent

  data class OnlineUsers(val usernames: List<String>) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      onlineUsers = onlineUsers { usernames.addAll(this@OnlineUsers.usernames) }
    }
  }

  data class IncomingRequest(val from: String) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      incomingRequest = incomingRequest { from = this@IncomingRequest.from }
    }
  }

  data class RequestRejected(val peer: String, val reason: String) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      requestRejected = requestRejected {
        peer = this@RequestRejected.peer
        reason = this@RequestRejected.reason
      }
    }
  }

  data class ChatStarted(val peer: String, val history: List<ChatMessageModel>) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      chatStarted = chatStarted {
        peer = this@ChatStarted.peer
        history.addAll(this@ChatStarted.history.map { it.toProto() })
      }
    }
  }

  data class Message(val message: ChatMessageModel) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent { chatMessage = message.toProto() }
  }

  data class PeerLeft(val peer: String) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      peerLeft = peerLeft { peer = this@PeerLeft.peer }
    }
  }

  data class Notice(val text: String) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      notice = notice { text = this@Notice.text }
    }
  }
}
