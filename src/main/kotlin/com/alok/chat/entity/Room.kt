package com.alok.chat.entity

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table

@Entity
@Table(name = "rooms")
class Room(
  var name: String,
  @ManyToOne @JoinColumn(name = "admin_id") var admin: RegisteredUser,
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY) var id: Long? = null,
)
