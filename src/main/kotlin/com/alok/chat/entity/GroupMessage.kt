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
@Table(name = "group_messages")
class GroupMessage(
  @ManyToOne @JoinColumn(name = "room_id") var room: Room,
  @ManyToOne @JoinColumn(name = "sender_id") var sender: RegisteredUser,
  var text: String,
  @Column(name = "sent_at") var sentAt: Instant = Instant.now(),
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)
