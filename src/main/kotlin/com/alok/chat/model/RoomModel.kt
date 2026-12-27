package com.alok.chat.model

import com.alok.chat.entity.Participant
import com.alok.chat.entity.Room
import com.alok.chat.proto.ListMyRoomsResponse
import com.alok.chat.proto.listMyRoomsResponse
import com.alok.chat.proto.room as roomProto

data class RoomModel(val id: Long, val name: String, val admin: String, val members: List<String>) {
  fun toProto() = roomProto {
    id = this@RoomModel.id
    name = this@RoomModel.name
    admin = this@RoomModel.admin
    members.addAll(this@RoomModel.members)
  }

  companion object {
    fun of(room: Room, participants: List<Participant>) =
      RoomModel(room.id!!, room.name, room.admin.username, participants.map { it.user.username })
  }
}

fun List<RoomModel>.toProto(): ListMyRoomsResponse = listMyRoomsResponse {
  rooms.addAll(this@toProto.map { it.toProto() })
}
