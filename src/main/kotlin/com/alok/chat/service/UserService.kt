package com.alok.chat.service

import com.alok.chat.model.UserStatus
import com.alok.chat.repository.UserRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Service

@Service
class UserService(private val registry: SessionRegistry, private val users: UserRepository) {

  suspend fun listUsers(me: ChatSession): List<UserStatus> {
    // Snapshot who is online before reading the DB. A disconnect writes last_seen and only then
    // leaves the registry, so anyone missing from this snapshot already has their last_seen stored.
    val online = registry.all().map { it.username }.toSet()
    val all = withContext(Dispatchers.IO) { users.findAllByOrderByUsernameAsc() }
    return all
      .filter { it.id != me.userId }
      .map { UserStatus(it.username, it.username in online, it.lastSeen) }
  }
}
