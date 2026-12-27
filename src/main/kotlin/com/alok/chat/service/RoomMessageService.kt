package com.alok.chat.service

import com.alok.chat.entity.GroupMessage
import com.alok.chat.model.ChatEvent
import com.alok.chat.model.RoomHistory
import com.alok.chat.model.RoomMessageModel
import com.alok.chat.repository.GroupMessageRepository
import com.alok.chat.repository.ParticipantRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service

/** Messages inside rooms. Only members can post or read; others get NOT_FOUND. */
@Service
class RoomMessageService(
  private val registry: SessionRegistry,
  private val db: DbTransaction,
  private val tracker: RoomReceiptTracker,
  private val participants: ParticipantRepository,
  private val groupMessages: GroupMessageRepository,
) {

  /**
   * Stores the message and pushes it to every other member who is online. The sender has seen their
   * own message, so their cursors move past it.
   */
  suspend fun send(me: ChatSession, roomId: Long, text: String): RoomMessageModel {
    if (text.isBlank()) throw BadRequestException("message text is required")
    val (model, recipients, changes) =
      db.run {
        tracker.lock(roomId)
        val membership =
          participants.findByRoomIdAndUserId(roomId, me.userId)
            ?: throw NotFoundException("room $roomId does not exist")
        val before = tracker.views(roomId)
        val saved = groupMessages.save(GroupMessage(membership.room, membership.user, text))
        participants.advanceRead(roomId, me.userId, saved.id!!)
        val members = participants.findAllByRoomIdOrderById(roomId)
        Triple(
          RoomMessageModel.of(saved, members),
          members.filter { it.user.id != me.userId }.map { it.user.username },
          // Posting means the sender has read everything before it, which can move others' ticks.
          tracker.changesSince(roomId, before),
        )
      }
    recipients.forEach {
      registry.findByUsername(it)?.push(ChatEvent.RoomMessageReceived(model))
    }
    tracker.publish(changes)
    return model
  }

  /** The page of the room's messages that ends just before [beforeId] (0 = the latest). */
  suspend fun history(me: ChatSession, roomId: Long, beforeId: Long, limit: Int): RoomHistory {
    val size = if (limit <= 0) DEFAULT_PAGE else minOf(limit, MAX_PAGE)
    return db.run {
      participants.findByRoomIdAndUserId(roomId, me.userId)
        ?: throw NotFoundException("room $roomId does not exist")
      // One extra row tells us whether an older page exists.
      val rows = groupMessages.findPage(roomId, beforeId, PageRequest.of(0, size + 1))
      val members = participants.findAllByRoomIdOrderById(roomId)
      RoomHistory(
        rows.take(size).reversed().map { RoomMessageModel.of(it, members) },
        hasMore = rows.size > size,
      )
    }
  }

  /**
   * Messages in [me]'s rooms past their delivered cursor: sent while they were offline or unacked.
   */
  suspend fun undelivered(me: ChatSession): List<RoomMessageModel> =
    withContext(Dispatchers.IO) {
      groupMessages.findUndelivered(me.userId).map { RoomMessageModel.of(it) }
    }

  private companion object {
    const val DEFAULT_PAGE = 50
    const val MAX_PAGE = 200
  }
}
