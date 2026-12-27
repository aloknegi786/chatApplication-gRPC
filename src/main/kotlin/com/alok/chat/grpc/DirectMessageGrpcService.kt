package com.alok.chat.grpc

import com.alok.chat.proto.DirectMessage
import com.alok.chat.proto.DirectMessageServiceGrpcKt
import com.alok.chat.proto.GetDirectHistoryRequest
import com.alok.chat.proto.GetDirectHistoryResponse
import com.alok.chat.proto.SendDirectMessageRequest
import com.alok.chat.service.DirectMessageService
import org.springframework.stereotype.Service

@Service
class DirectMessageGrpcService(private val directMessages: DirectMessageService) :
  DirectMessageServiceGrpcKt.DirectMessageServiceCoroutineImplBase() {

  override suspend fun sendMessage(request: SendDirectMessageRequest): DirectMessage = mapErrors {
    directMessages.send(currentSession(), request.receiver, request.text).toProto()
  }

  override suspend fun getHistory(request: GetDirectHistoryRequest): GetDirectHistoryResponse =
    mapErrors {
      directMessages
        .history(currentSession(), request.peer, request.beforeId, request.limit)
        .toProto()
    }
}
