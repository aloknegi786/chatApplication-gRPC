package com.alok.chat.service

import com.alok.chat.entity.StoredMessage
import com.alok.chat.model.ChatEvent
import com.alok.chat.model.DeliveryStatus
import com.alok.chat.repository.GroupMessageRepository
import com.alok.chat.repository.MessageRepository
import com.alok.chat.repository.ParticipantRepository
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Service

/**
 * Acknowledgements from the receiving client.
 *
 * Direct messages are acked by id. Only the receiver can advance a message; ids that belong to
 * someone else, do not exist or are already at that state are ignored, and the sender is told about
 * every change that actually happened.
 *
 * Room messages are acked with a cursor: everything up to an id. Cursors only move forward and are
 * capped at the room's newest message. People who have posted in the room are told when the minimum
 * across the other members moves.
 */
@Service
class ReceiptService(
  private val registry: SessionRegistry,
  private val messages: MessageRepository,
  private val db: DbTransaction,
  private val participants: ParticipantRepository,
  private val groupMessages: GroupMessageRepository,
  private val tracker: RoomReceiptTracker,
) {

  suspend fun ackDelivered(me: ChatSession, messageIds: List<Long>) {
    val changed =
      withContext(Dispatchers.IO) {
        val pending = ownPending(me, messageIds) { it.deliveredAt == null }
        if (pending.isNotEmpty()) messages.markDelivered(pending.map { it.id!! }, Instant.now())
        pending
      }
    notifySenders(changed, DeliveryStatus.DELIVERED)
  }

  suspend fun markRead(me: ChatSession, messageIds: List<Long>) {
    val changed =
      withContext(Dispatchers.IO) {
        val pending = ownPending(me, messageIds) { it.readAt == null }
        if (pending.isNotEmpty()) messages.markRead(pending.map { it.id!! }, Instant.now())
        pending
      }
    notifySenders(changed, DeliveryStatus.READ)
  }

  suspend fun ackRoomDelivered(me: ChatSession, roomId: Long, upToId: Long) =
    advanceRoom(me, roomId, upToId) { participants.advanceDelivered(roomId, me.userId, it) }

  suspend fun markRoomRead(me: ChatSession, roomId: Long, upToId: Long) =
    advanceRoom(me, roomId, upToId) { participants.advanceRead(roomId, me.userId, it) }

  private suspend fun advanceRoom(
    me: ChatSession,
    roomId: Long,
    upToId: Long,
    advance: (Long) -> Unit,
  ) {
    if (upToId <= 0) throw BadRequestException("up_to_id must be positive")
    val events = db.run {
      tracker.lock(roomId)
      participants.findByRoomIdAndUserId(roomId, me.userId)
        ?: throw NotFoundException("room $roomId does not exist")
      val target = minOf(upToId, groupMessages.latestId(roomId))
      if (target <= 0) {
        emptyList()
      } else {
        val before = tracker.views(roomId)
        advance(target)
        tracker.changesSince(roomId, before)
      }
    }
    tracker.publish(events)
  }

  private fun ownPending(
    me: ChatSession,
    ids: List<Long>,
    notYet: (StoredMessage) -> Boolean,
  ): List<StoredMessage> =
    if (ids.isEmpty()) emptyList()
    else messages.findAllById(ids.distinct()).filter { it.receiver.id == me.userId && notYet(it) }

  private fun notifySenders(changed: List<StoredMessage>, status: DeliveryStatus) {
    changed.forEach {
      registry
        .findByUsername(it.sender.username)
        ?.push(ChatEvent.MessageStatusChanged(it.id!!, status))
    }
  }
}
