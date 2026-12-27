package com.alok.chat.grpc

import com.alok.chat.proto.SessionServiceGrpc
import com.alok.chat.service.ChatSession
import com.alok.chat.service.SessionRegistry
import io.grpc.Context
import io.grpc.Contexts
import io.grpc.Metadata
import io.grpc.ServerCall
import io.grpc.ServerCallHandler
import io.grpc.ServerInterceptor
import io.grpc.Status
import io.grpc.StatusException
import org.springframework.grpc.server.GlobalServerInterceptor
import org.springframework.stereotype.Component

private val SESSION_ID_HEADER: Metadata.Key<String> =
  Metadata.Key.of("x-session-id", Metadata.ASCII_STRING_MARSHALLER)

private val CURRENT_SESSION: Context.Key<ChatSession> = Context.key("chat-session")

fun currentSession(): ChatSession =
  CURRENT_SESSION.get() ?: throw StatusException(Status.UNAUTHENTICATED)

/** Reads the x-session-id header, resolves it to a live session */
@Component
@GlobalServerInterceptor
class SessionInterceptor(private val registry: SessionRegistry) : ServerInterceptor {
  override fun <ReqT, RespT> interceptCall(
    call: ServerCall<ReqT, RespT>,
    headers: Metadata,
    next: ServerCallHandler<ReqT, RespT>,
  ): ServerCall.Listener<ReqT> {
    if (
      call.methodDescriptor.fullMethodName == SessionServiceGrpc.getConnectMethod().fullMethodName
    ) {
      return next.startCall(call, headers)
    }
    val session = headers.get(SESSION_ID_HEADER)?.let { registry.findById(it) }
    if (session == null) {
      call.close(
        Status.UNAUTHENTICATED.withDescription("missing or unknown x-session-id"),
        Metadata(),
      )
      return object : ServerCall.Listener<ReqT>() {}
    }
    session.touch()
    return Contexts.interceptCall(
      Context.current().withValue(CURRENT_SESSION, session),
      call,
      headers,
      next,
    )
  }
}
