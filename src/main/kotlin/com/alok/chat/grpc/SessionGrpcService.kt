package com.alok.chat.grpc

import com.alok.chat.model.ChatEvent
import com.alok.chat.proto.ConnectRequest
import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.SessionServiceGrpcKt
import com.alok.chat.service.SessionService
import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import org.springframework.stereotype.Service

@Service
class SessionGrpcService(private val sessions: SessionService) :
  SessionServiceGrpcKt.SessionServiceCoroutineImplBase() {

  override fun connect(request: ConnectRequest): Flow<ServerEvent> = channelFlow {
    val username = request.username.trim()
    if (username.isBlank()) {
      throw StatusException(Status.INVALID_ARGUMENT.withDescription("username is required"))
    }
    val outbox = Channel<ChatEvent>(Channel.UNLIMITED)
    val session =
      sessions.connect(username, outbox)
        ?: throw StatusException(
          Status.ALREADY_EXISTS.withDescription("username '$username' is already online"),
        )
    try {
      for (event in outbox) send(event.toProto())
    } finally {
      outbox.close()
      sessions.disconnect(session)
    }
  }
}
