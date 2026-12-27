package com.alok.chat.model

import com.alok.chat.entity.StoredMessage
import com.alok.chat.proto.DirectMessage
import com.alok.chat.proto.GetDirectHistoryResponse
import com.alok.chat.proto.directMessage
import com.alok.chat.proto.getDirectHistoryResponse
import java.time.Instant

data class DirectMessageModel(
  val id: Long,
  val sender: String,
  val receiver: String,
  val text: String,
  val sentAt: Instant,
  val status: DeliveryStatus,
) {
  fun toProto(): DirectMessage = directMessage {
    id = this@DirectMessageModel.id
    sender = this@DirectMessageModel.sender
    receiver = this@DirectMessageModel.receiver
    text = this@DirectMessageModel.text
    sentAtMs = this@DirectMessageModel.sentAt.toEpochMilli()
    status = this@DirectMessageModel.status.toProto()
  }

  companion object {
    fun StoredMessage.toModel(): DirectMessageModel =
      DirectMessageModel(
        id = id!!,
        sender = sender.username,
        receiver = receiver.username,
        text = text,
        sentAt = sentAt,
        status =
          when {
            readAt != null -> DeliveryStatus.READ
            deliveredAt != null -> DeliveryStatus.DELIVERED
            else -> DeliveryStatus.SAVED
          },
      )
  }
}

data class DirectHistory(val messages: List<DirectMessageModel>, val hasMore: Boolean) {
  fun toProto(): GetDirectHistoryResponse = getDirectHistoryResponse {
    messages.addAll(this@DirectHistory.messages.map { it.toProto() })
    hasMore = this@DirectHistory.hasMore
  }
}
