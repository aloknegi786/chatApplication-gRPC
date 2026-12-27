package com.alok.chat.service

import com.alok.chat.model.ChatEvent
import com.alok.chat.repository.GroupMessageRepository
import com.alok.chat.repository.ParticipantRepository
import com.alok.chat.repository.RoomRepository
import org.springframework.stereotype.Component

/**
 * Works out when a room's ticks change for the people who sent messages in it.
 *
 * A member's view of their own messages is: delivered once ANY other member has received them (the
 * maximum delivered cursor over everyone else), read once EVERY other member has read them (the
 * minimum read cursor). Take a snapshot with [views] before changing cursors or membership, then
 * ask [changesSince] what moved; both read the DB, so call them inside the same transaction as the
 * change.
 */
@Component
class RoomReceiptTracker(
  private val registry: SessionRegistry,
  private val rooms: RoomRepository,
  private val participants: ParticipantRepository,
  private val groupMessages: GroupMessageRepository,
) {
  data class View(val delivered: Long, val read: Long)

  /**
   * Serialises everything that moves a room's cursors or membership. Take it first in the
   * transaction, before reading [views]: two members acking at the same moment would otherwise each
   * compute their change without the other's, and nobody would be told. It also makes a missing
   * room NOT_FOUND.
   */
  fun lock(roomId: Long) {
    rooms.lockById(roomId) ?: throw NotFoundException("room $roomId does not exist")
  }

  /** What each member would see right now, by username. */
  fun views(roomId: Long): Map<String, View> {
    val members = participants.findAllByRoomIdOrderById(roomId)
    return members.associate { me ->
      val others = members.filter { it.user.id != me.user.id }
      me.user.username to
        View(
          delivered = others.maxOfOrNull { it.lastDeliveredId } ?: 0,
          read = others.minOfOrNull { it.lastReadId } ?: 0,
        )
    }
  }

  /** The events for members who have posted in the room and whose view differs from [before]. */
  fun changesSince(roomId: Long, before: Map<String, View>): List<Pair<String, ChatEvent>> {
    val senders = groupMessages.findSenderUsernames(roomId).toSet()
    return views(roomId)
      .filter { (name, view) -> name in senders && before[name] != view }
      .map { (name, view) ->
        name to ChatEvent.RoomReceiptUpdated(roomId, view.delivered, view.read)
      }
  }

  /** Pushes the events to whoever of those members is online. Call it after the commit. */
  fun publish(events: List<Pair<String, ChatEvent>>) {
    events.forEach { (name, event) -> registry.findByUsername(name)?.push(event) }
  }
}
