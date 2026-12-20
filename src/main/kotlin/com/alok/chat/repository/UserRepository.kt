package com.alok.chat.repository

import com.alok.chat.entity.RegisteredUser
import org.springframework.data.jpa.repository.JpaRepository

interface UserRepository : JpaRepository<RegisteredUser, String> {
  fun findAllByOrderByUsernameAsc(): List<RegisteredUser>
}
