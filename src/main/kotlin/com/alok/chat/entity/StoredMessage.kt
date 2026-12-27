package com.alok.chat.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "messages")
class StoredMessage(
  @ManyToOne @JoinColumn(name = "sender_id") var sender: RegisteredUser,
  @ManyToOne @JoinColumn(name = "receiver_id") var receiver: RegisteredUser,
  var text: String,
  @Column(name = "sent_at") var sentAt: Instant = Instant.now(),
  @Column(name = "delivered_at") var deliveredAt: Instant? = null,
  @Column(name = "read_at") var readAt: Instant? = null,
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)
