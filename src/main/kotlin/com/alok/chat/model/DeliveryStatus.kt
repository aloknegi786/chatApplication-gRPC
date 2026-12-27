package com.alok.chat.model

import com.alok.chat.proto.MessageStatus

enum class DeliveryStatus {
  SAVED,
  DELIVERED,
  READ;

  fun toProto(): MessageStatus =
    when (this) {
      SAVED -> MessageStatus.SAVED
      DELIVERED -> MessageStatus.DELIVERED
      READ -> MessageStatus.READ
    }
}
