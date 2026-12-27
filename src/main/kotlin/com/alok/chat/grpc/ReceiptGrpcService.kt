package com.alok.chat.grpc

import com.alok.chat.proto.AckDeliveredRequest
import com.alok.chat.proto.AckDeliveredResponse
import com.alok.chat.proto.MarkReadRequest
import com.alok.chat.proto.MarkReadResponse
import com.alok.chat.proto.ReceiptServiceGrpcKt
import com.alok.chat.proto.ReceiptTarget
import com.alok.chat.proto.ReceiptTarget.TargetCase
import com.alok.chat.proto.ackDeliveredResponse
import com.alok.chat.proto.markReadResponse
import com.alok.chat.service.BadRequestException
import com.alok.chat.service.ReceiptService
import org.springframework.stereotype.Service

@Service
class ReceiptGrpcService(private val receipts: ReceiptService) :
  ReceiptServiceGrpcKt.ReceiptServiceCoroutineImplBase() {

  override suspend fun ackDelivered(request: AckDeliveredRequest): AckDeliveredResponse =
    mapErrors {
      val me = currentSession()
      forTarget(
        request.target,
        direct = { receipts.ackDelivered(me, it) },
        room = { roomId, upTo -> receipts.ackRoomDelivered(me, roomId, upTo) },
      )
      ackDeliveredResponse {}
    }

  override suspend fun markRead(request: MarkReadRequest): MarkReadResponse = mapErrors {
    val me = currentSession()
    forTarget(
      request.target,
      direct = { receipts.markRead(me, it) },
      room = { roomId, upTo -> receipts.markRoomRead(me, roomId, upTo) },
    )
    markReadResponse {}
  }

  private suspend fun forTarget(
    target: ReceiptTarget,
    direct: suspend (List<Long>) -> Unit,
    room: suspend (roomId: Long, upToId: Long) -> Unit,
  ) {
    when (target.targetCase) {
      TargetCase.DIRECT -> direct(target.direct.messageIdsList)
      TargetCase.ROOM -> room(target.room.roomId, target.room.upToId)
      else -> throw BadRequestException("a receipt target is required")
    }
  }
}
