package com.alok.chat.repository

import com.alok.chat.entity.RegisteredUser
import java.time.Instant
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional

interface UserRepository : JpaRepository<RegisteredUser, Long> {
  fun findByUsername(username: String): RegisteredUser?

  fun existsByUsername(username: String): Boolean

  fun findAllByOrderByUsernameAsc(): List<RegisteredUser>

  @Transactional
  @Modifying
  @Query("update RegisteredUser u set u.lastSeen = :at where u.id = :id")
  fun updateLastSeen(@Param("id") id: Long, @Param("at") at: Instant)
}
