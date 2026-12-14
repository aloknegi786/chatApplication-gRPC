package com.alok.chat.model

import com.alok.chat.entity.StoredMessage
import com.alok.chat.proto.ChatMessage
import com.alok.chat.proto.chatMessage
import java.time.Instant

data class ChatMessageModel(
  val sender: String,
  val recipient: String,
  val text: String,
  val sentAt: Instant,
) {
  fun toProto(): ChatMessage = chatMessage {
    sender = this@ChatMessageModel.sender
    recipient = this@ChatMessageModel.recipient
    text = this@ChatMessageModel.text
    sentAtMs = this@ChatMessageModel.sentAt.toEpochMilli()
  }

  fun toEntity(): StoredMessage = StoredMessage(sender, recipient, text, sentAt)

  companion object {
    fun StoredMessage.toModel(): ChatMessageModel =
      ChatMessageModel(sender, recipient, text, sentAt)
  }
}
