package com.alok.chat.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table

/** A user's membership of a room, with their delivery and read cursors over its messages. */
@Entity
@Table(name = "participants")
class Participant(
  @ManyToOne @JoinColumn(name = "room_id") var room: Room,
  @ManyToOne @JoinColumn(name = "user_id") var user: RegisteredUser,
  @Column(name = "last_delivered_id") var lastDeliveredId: Long = 0,
  @Column(name = "last_read_id") var lastReadId: Long = 0,
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)
