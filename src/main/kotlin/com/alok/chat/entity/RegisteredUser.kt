package com.alok.chat.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "users")
class RegisteredUser(
  @Id var username: String = "",
  @Column(name = "created_at") var createdAt: Instant = Instant.now(),
)
