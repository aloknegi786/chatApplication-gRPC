package com.alok.chat.grpc

import com.alok.chat.model.ChatEvent
import com.alok.chat.proto.ChatServiceGrpcKt
import com.alok.chat.proto.ClientEvent
import com.alok.chat.proto.ClientEvent.EventCase
import com.alok.chat.proto.ServerEvent
import com.alok.chat.service.ChatService
import com.alok.chat.service.ChatSession
import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import org.springframework.stereotype.Service

@Service
class ChatGrpcService(private val chatService: ChatService) :
  ChatServiceGrpcKt.ChatServiceCoroutineImplBase() {

  override fun connect(requests: Flow<ClientEvent>): Flow<ServerEvent> = channelFlow {
    val outbox = Channel<ChatEvent>(Channel.UNLIMITED)

    val reader = launch {
      var session: ChatSession? = null
      try {
        requests.collect { event ->
          val current = session
          if (current == null) {
            session = register(event, outbox)
          }
          else {
            dispatch(current, event)
          }
        }
      } finally {
        session?.let { chatService.disconnect(it) }
        outbox.close()
      }
    }

    for (event in outbox) send(event.toProto())
    reader.join()
  }

  private fun register(first: ClientEvent, outbox: SendChannel<ChatEvent>): ChatSession {
    val name = first.hello.username.trim()
    if (first.eventCase != EventCase.HELLO || name.isBlank()) {
      throw StatusException(
        Status.FAILED_PRECONDITION.withDescription("first event must be Hello with a username"),
      )
    }
    return chatService.register(name, outbox)
      ?: throw StatusException(
        Status.ALREADY_EXISTS.withDescription("username '$name' is already online"),
      )
  }

  private suspend fun dispatch(me: ChatSession, event: ClientEvent) {
    when (event.eventCase) {
      EventCase.LIST_USERS -> chatService.listUsers(me)
      EventCase.CHAT_REQUEST -> chatService.requestChat(me, event.chatRequest.to.trim())
      EventCase.RESPOND -> chatService.respond(me, event.respond.accept)
      EventCase.SEND_MESSAGE -> chatService.sendMessage(me, event.sendMessage.text)
      EventCase.LEAVE -> chatService.leave(me)
      EventCase.HELLO -> me.push(ChatEvent.Notice("you are already connected as ${me.username}"))
      EventCase.EVENT_NOT_SET,
      null -> me.push(ChatEvent.Notice("empty event ignored"))
    }
  }
}
