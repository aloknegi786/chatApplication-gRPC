package com.alok.chat.service

import com.alok.chat.entity.StoredMessage
import com.alok.chat.model.ChatEvent
import com.alok.chat.model.DirectHistory
import com.alok.chat.model.DirectMessageModel
import com.alok.chat.model.DirectMessageModel.Companion.toModel
import com.alok.chat.repository.MessageRepository
import com.alok.chat.repository.UserRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service

@Service
class DirectMessageService(
  private val registry: SessionRegistry,
  private val messages: MessageRepository,
  private val users: UserRepository,
) {

  suspend fun send(me: ChatSession, receiver: String, text: String): DirectMessageModel {
    val to = receiver.trim()
    if (text.isBlank()) throw BadRequestException("message text is required")
    if (to == me.username) throw BadRequestException("you cannot message yourself")

    val saved =
      withContext(Dispatchers.IO) {
        val recipient =
          users.findByUsername(to) ?: throw NotFoundException("user '$to' does not exist")
        val sender = users.findById(me.userId).orElseThrow { NotFoundException("unknown caller") }
        messages.save(StoredMessage(sender, recipient, text)).toModel()
      }
    registry.findByUsername(to)?.push(ChatEvent.DirectMessageReceived(saved))
    return saved
  }

  suspend fun history(me: ChatSession, peer: String, beforeId: Long, limit: Int): DirectHistory {
    val size = if (limit <= 0) DEFAULT_PAGE else minOf(limit, MAX_PAGE)
    return withContext(Dispatchers.IO) {
      val other =
        users.findByUsername(peer.trim())
          ?: throw NotFoundException("user '${peer.trim()}' does not exist")

      val rows = messages.findPage(me.userId, other.id!!, beforeId, PageRequest.of(0, size + 1))
      DirectHistory(rows.take(size).reversed().map { it.toModel() }, hasMore = rows.size > size)
    }
  }

  suspend fun undelivered(me: ChatSession): List<DirectMessageModel> =
    withContext(Dispatchers.IO) { messages.findUndelivered(me.userId).map { it.toModel() } }

  private companion object {
    const val DEFAULT_PAGE = 50
    const val MAX_PAGE = 200
  }
}
