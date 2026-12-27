package com.alok.chat.model

import com.alok.chat.entity.GroupMessage
import com.alok.chat.entity.Participant
import com.alok.chat.proto.GetRoomHistoryResponse
import com.alok.chat.proto.RoomMessage
import com.alok.chat.proto.getRoomHistoryResponse
import com.alok.chat.proto.roomMessage
import java.time.Instant

data class RoomMessageModel(
  val id: Long,
  val roomId: Long,
  val sender: String,
  val text: String,
  val sentAt: Instant,
  val status: DeliveryStatus,
) {
  fun toProto(): RoomMessage = roomMessage {
    id = this@RoomMessageModel.id
    roomId = this@RoomMessageModel.roomId
    sender = this@RoomMessageModel.sender
    text = this@RoomMessageModel.text
    sentAtMs = this@RoomMessageModel.sentAt.toEpochMilli()
    status = this@RoomMessageModel.status.toProto()
  }

  companion object {
    fun of(message: GroupMessage, members: List<Participant>): RoomMessageModel {
      val others = members.filter { it.user.id != message.sender.id }
      val id = message.id!!
      val status =
        when {
          others.isEmpty() -> DeliveryStatus.SAVED
          others.all { it.lastReadId >= id } -> DeliveryStatus.READ
          others.any { it.lastDeliveredId >= id } -> DeliveryStatus.DELIVERED
          else -> DeliveryStatus.SAVED
        }
      return of(message, status)
    }

    fun of(message: GroupMessage, status: DeliveryStatus = DeliveryStatus.SAVED) =
      RoomMessageModel(
        message.id!!,
        message.room.id!!,
        message.sender.username,
        message.text,
        message.sentAt,
        status,
      )
  }
}

data class RoomHistory(val messages: List<RoomMessageModel>, val hasMore: Boolean) {
  fun toProto(): GetRoomHistoryResponse = getRoomHistoryResponse {
    messages.addAll(this@RoomHistory.messages.map { it.toProto() })
    hasMore = this@RoomHistory.hasMore
  }
}
