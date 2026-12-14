package com.alok.chat.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "messages")
class StoredMessage(
  var sender: String = "",
  var recipient: String = "",
  var text: String = "",
  @Column(name = "sent_at") var sentAt: Instant = Instant.now(),
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)
