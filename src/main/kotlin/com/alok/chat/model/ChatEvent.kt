package com.alok.chat.model

import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.chatOpened
import com.alok.chat.proto.notice
import com.alok.chat.proto.serverEvent
import com.alok.chat.proto.userList

sealed interface ChatEvent {
  fun toProto(): ServerEvent

  data class UserList(val users: List<UserStatus>) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      userList = userList { users.addAll(this@UserList.users.map { it.toProto() }) }
    }
  }

  data class ChatOpened(val peer: String, val history: List<ChatMessageModel>) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      chatOpened = chatOpened {
        peer = this@ChatOpened.peer
        history.addAll(this@ChatOpened.history.map { it.toProto() })
      }
    }
  }

  data class Message(val message: ChatMessageModel) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent { chatMessage = message.toProto() }
  }

  data class Notice(val text: String) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      notice = notice { text = this@Notice.text }
    }
  }
}
