package com.alok.chat.grpc

import com.alok.chat.proto.GetRoomHistoryRequest
import com.alok.chat.proto.GetRoomHistoryResponse
import com.alok.chat.proto.RoomMessage
import com.alok.chat.proto.RoomMessageServiceGrpcKt
import com.alok.chat.proto.SendRoomMessageRequest
import com.alok.chat.service.RoomMessageService
import org.springframework.stereotype.Service

@Service
class RoomMessageGrpcService(private val roomMessages: RoomMessageService) :
  RoomMessageServiceGrpcKt.RoomMessageServiceCoroutineImplBase() {

  override suspend fun sendMessage(request: SendRoomMessageRequest): RoomMessage = mapErrors {
    roomMessages.send(currentSession(), request.roomId, request.text).toProto()
  }

  override suspend fun getHistory(request: GetRoomHistoryRequest): GetRoomHistoryResponse =
    mapErrors {
      roomMessages
        .history(currentSession(), request.roomId, request.beforeId, request.limit)
        .toProto()
    }
}
