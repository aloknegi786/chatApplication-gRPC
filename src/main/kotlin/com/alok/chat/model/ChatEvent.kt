package com.alok.chat.model

import com.alok.chat.proto.RoomMembersChanged.Change
import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.addedToRoom
import com.alok.chat.proto.connected
import com.alok.chat.proto.messageStatusChanged
import com.alok.chat.proto.removedFromRoom
import com.alok.chat.proto.roomMembersChanged
import com.alok.chat.proto.roomReceiptUpdated
import com.alok.chat.proto.serverEvent

sealed interface ChatEvent {
  fun toProto(): ServerEvent

  data class Connected(val sessionId: String) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      connected = connected { sessionId = this@Connected.sessionId }
    }
  }

  data class DirectMessageReceived(val message: DirectMessageModel) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent { directMessage = message.toProto() }
  }

  data class MessageStatusChanged(val messageId: Long, val status: DeliveryStatus) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      messageStatusChanged = messageStatusChanged {
        messageId = this@MessageStatusChanged.messageId
        status = this@MessageStatusChanged.status.toProto()
      }
    }
  }

  data class AddedToRoom(val room: RoomModel) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      addedToRoom = addedToRoom { room = this@AddedToRoom.room.toProto() }
    }
  }

  data class RemovedFromRoom(val roomId: Long) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      removedFromRoom = removedFromRoom { roomId = this@RemovedFromRoom.roomId }
    }
  }

  enum class MemberChange(val proto: Change) {
    JOINED(Change.JOINED),
    LEFT(Change.LEFT),
    REMOVED(Change.REMOVED),
  }

  data class RoomMembersChanged(
    val room: RoomModel,
    val username: String,
    val change: MemberChange,
  ) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      roomMembersChanged = roomMembersChanged {
        room = this@RoomMembersChanged.room.toProto()
        username = this@RoomMembersChanged.username
        change = this@RoomMembersChanged.change.proto
      }
    }
  }

  data class RoomMessageReceived(val message: RoomMessageModel) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent { roomMessage = message.toProto() }
  }

  data class RoomReceiptUpdated(val roomId: Long, val deliveredUpTo: Long, val readUpTo: Long) :
    ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      roomReceiptUpdated = roomReceiptUpdated {
        roomId = this@RoomReceiptUpdated.roomId
        deliveredUpTo = this@RoomReceiptUpdated.deliveredUpTo
        readUpTo = this@RoomReceiptUpdated.readUpTo
      }
    }
  }
}
