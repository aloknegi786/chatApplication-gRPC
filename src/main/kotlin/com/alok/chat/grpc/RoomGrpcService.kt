package com.alok.chat.grpc

import com.alok.chat.model.toProto
import com.alok.chat.proto.CreateRoomRequest
import com.alok.chat.proto.LeaveRoomRequest
import com.alok.chat.proto.LeaveRoomResponse
import com.alok.chat.proto.ListMyRoomsRequest
import com.alok.chat.proto.ListMyRoomsResponse
import com.alok.chat.proto.Room
import com.alok.chat.proto.RoomMemberRequest
import com.alok.chat.proto.RoomServiceGrpcKt
import com.alok.chat.proto.leaveRoomResponse
import com.alok.chat.service.RoomService
import org.springframework.stereotype.Service

@Service
class RoomGrpcService(private val roomService: RoomService) :
  RoomServiceGrpcKt.RoomServiceCoroutineImplBase() {

  override suspend fun createRoom(request: CreateRoomRequest): Room = mapErrors {
    roomService.create(currentSession(), request.name, request.membersList).toProto()
  }

  override suspend fun listMyRooms(request: ListMyRoomsRequest): ListMyRoomsResponse = mapErrors {
    roomService.listMine(currentSession()).toProto()
  }

  override suspend fun addMember(request: RoomMemberRequest): Room = mapErrors {
    roomService.addMember(currentSession(), request.roomId, request.username).toProto()
  }

  override suspend fun removeMember(request: RoomMemberRequest): Room = mapErrors {
    roomService.removeMember(currentSession(), request.roomId, request.username).toProto()
  }

  override suspend fun leaveRoom(request: LeaveRoomRequest): LeaveRoomResponse = mapErrors {
    roomService.leave(currentSession(), request.roomId)
    leaveRoomResponse {}
  }
}
