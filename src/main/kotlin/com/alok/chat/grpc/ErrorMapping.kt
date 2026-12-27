package com.alok.chat.grpc

import com.alok.chat.service.BadRequestException
import com.alok.chat.service.ConflictException
import com.alok.chat.service.ForbiddenException
import com.alok.chat.service.NotFoundException
import io.grpc.Status
import io.grpc.StatusException

inline fun <T> mapErrors(block: () -> T): T =
  try {
    block()
  } catch (e: NotFoundException) {
    throw StatusException(Status.NOT_FOUND.withDescription(e.message))
  } catch (e: BadRequestException) {
    throw StatusException(Status.INVALID_ARGUMENT.withDescription(e.message))
  } catch (e: ForbiddenException) {
    throw StatusException(Status.PERMISSION_DENIED.withDescription(e.message))
  } catch (e: ConflictException) {
    throw StatusException(Status.ALREADY_EXISTS.withDescription(e.message))
  }
