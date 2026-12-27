package com.alok.chat.grpc

import com.alok.chat.proto.ListUsersRequest
import com.alok.chat.proto.ListUsersResponse
import com.alok.chat.proto.UserServiceGrpcKt
import com.alok.chat.proto.listUsersResponse
import com.alok.chat.service.UserService
import org.springframework.stereotype.Service

@Service
class UserGrpcService(private val userService: UserService) :
  UserServiceGrpcKt.UserServiceCoroutineImplBase() {

  override suspend fun listUsers(request: ListUsersRequest): ListUsersResponse {
    val others = userService.listUsers(currentSession())
    return listUsersResponse { users.addAll(others.map { it.toProto() }) }
  }
}
