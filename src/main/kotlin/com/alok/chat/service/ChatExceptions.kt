package com.alok.chat.service

/** The request refers to something that does not exist (or that the caller may not know about). */
class NotFoundException(message: String) : RuntimeException(message)

/** The request is not valid as stated. */
class BadRequestException(message: String) : RuntimeException(message)

/** The caller is known but not allowed to do this. */
class ForbiddenException(message: String) : RuntimeException(message)

/** The request clashes with the current state, e.g. adding someone who is already a member. */
class ConflictException(message: String) : RuntimeException(message)
