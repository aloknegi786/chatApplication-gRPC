package com.alok.chat.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "users")
class RegisteredUser(
  var username: String,
  @Column(name = "last_seen") var lastSeen: Instant? = null,
  @Column(name = "created_at") var createdAt: Instant = Instant.now(),
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)
