package com.alok.chat.service

import com.alok.chat.entity.Participant
import com.alok.chat.entity.Room
import com.alok.chat.model.ChatEvent
import com.alok.chat.model.RoomModel
import com.alok.chat.repository.GroupMessageRepository
import com.alok.chat.repository.ParticipantRepository
import com.alok.chat.repository.RoomRepository
import com.alok.chat.repository.UserRepository
import org.springframework.stereotype.Service

@Service
class RoomService(
  private val registry: SessionRegistry,
  private val rooms: RoomRepository,
  private val participants: ParticipantRepository,
  private val groupMessages: GroupMessageRepository,
  private val users: UserRepository,
  private val tracker: RoomReceiptTracker,
  private val db: DbTransaction,
) {

  suspend fun create(me: ChatSession, name: String, memberNames: List<String>): RoomModel {
    val roomName = name.trim()
    if (roomName.isEmpty()) throw BadRequestException("room name is required")
    if (roomName.length > MAX_NAME) throw BadRequestException("room name is too long")
    val invited =
      memberNames
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .filter { it != me.username }

    val room = inTransaction {
      val admin = users.findById(me.userId).orElseThrow { NotFoundException("unknown caller") }
      val others = invited.map {
        users.findByUsername(it) ?: throw NotFoundException("user '$it' does not exist")
      }
      val saved = rooms.save(Room(roomName, admin))
      participants.save(Participant(saved, admin))
      others.forEach { participants.save(Participant(saved, it)) }
      modelOf(saved)
    }
    invited.forEach { push(it, ChatEvent.AddedToRoom(room)) }
    return room
  }

  suspend fun listMine(me: ChatSession): List<RoomModel> = inTransaction {
    rooms.findAllByMember(me.userId).map { modelOf(it) }
  }

  suspend fun addMember(me: ChatSession, roomId: Long, username: String): RoomModel {
    val target = username.trim()
    val room = inTransaction {
      val room = adminRoom(me, roomId)
      val user =
        users.findByUsername(target) ?: throw NotFoundException("user '$target' does not exist")
      if (participants.findByRoomIdAndUserId(roomId, user.id!!) != null) {
        throw ConflictException("'$target' is already in this room")
      }
      val latest = groupMessages.latestId(roomId)
      participants.save(Participant(room, user, lastDeliveredId = latest, lastReadId = latest))
      modelOf(room)
    }
    push(target, ChatEvent.AddedToRoom(room))
    tellMembers(room, me.username, target, ChatEvent.MemberChange.JOINED, except = setOf(target))
    return room
  }

  suspend fun removeMember(me: ChatSession, roomId: Long, username: String): RoomModel {
    val target = username.trim()
    val (room, changes) =
      inTransaction {
        tracker.lock(roomId)
        val room = adminRoom(me, roomId)
        val before = tracker.views(roomId)
        val user =
          users.findByUsername(target) ?: throw NotFoundException("user '$target' does not exist")
        val membership =
          participants.findByRoomIdAndUserId(roomId, user.id!!)
            ?: throw NotFoundException("'$target' is not in this room")
        if (user.id == room.admin.id) {
          throw BadRequestException("the admin cannot be removed; they must leave the room")
        }
        participants.delete(membership)
        // Whoever was holding back the ticks no longer counts.
        modelOf(room) to tracker.changesSince(roomId, before)
      }
    push(target, ChatEvent.RemovedFromRoom(roomId))
    tellMembers(room, me.username, target, ChatEvent.MemberChange.REMOVED)
    tracker.publish(changes)
    return room
  }

  suspend fun leave(me: ChatSession, roomId: Long) {
    val (changes, after) =
      inTransaction {
        tracker.lock(roomId)
        val membership =
          participants.findByRoomIdAndUserId(roomId, me.userId)
            ?: throw NotFoundException("room $roomId does not exist")
        val room = membership.room
        val before = tracker.views(roomId)
        val remaining =
          participants.findAllByRoomIdOrderById(roomId).filter { it.id != membership.id }
        participants.delete(membership)
        if (remaining.isEmpty()) {
          rooms.delete(room)
          emptyList<Pair<String, ChatEvent>>() to null
        } else {
          if (room.admin.id == me.userId) {
            room.admin = remaining.first().user
            rooms.save(room)
          }
          tracker.changesSince(roomId, before) to modelOf(room)
        }
      }
    after?.let { tellMembers(it, me.username, me.username, ChatEvent.MemberChange.LEFT) }
    tracker.publish(changes)
  }

  private fun adminRoom(me: ChatSession, roomId: Long): Room {
    val membership =
      participants.findByRoomIdAndUserId(roomId, me.userId)
        ?: throw NotFoundException("room $roomId does not exist")
    if (membership.room.admin.id != me.userId)
      throw ForbiddenException("only the room admin can do this")
    return membership.room
  }

  private fun modelOf(room: Room) =
    RoomModel.of(room, participants.findAllByRoomIdOrderById(room.id!!))

  /** Tells everyone still in [room], except the person who made the change, who already knows. */
  private fun tellMembers(
    room: RoomModel,
    actor: String,
    who: String,
    change: ChatEvent.MemberChange,
    except: Set<String> = emptySet(),
  ) {
    val event = ChatEvent.RoomMembersChanged(room, who, change)
    room.members.filter { it != actor && it !in except }.forEach { push(it, event) }
  }

  private fun push(username: String, event: ChatEvent) {
    registry.findByUsername(username)?.push(event)
  }

  private suspend fun <T : Any> inTransaction(block: () -> T): T = db.run(block)

  private companion object {
    const val MAX_NAME = 64
  }
}
