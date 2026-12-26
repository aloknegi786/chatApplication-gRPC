package com.alok.chat.repository

import com.alok.chat.entity.Participant
import org.springframework.data.jpa.repository.JpaRepository

interface ParticipantRepository : JpaRepository<Participant, Long> {
  fun findAllByRoomId(roomId: Long): List<Participant>

  fun findAllByUserId(userId: Long): List<Participant>

  fun findByRoomIdAndUserId(roomId: Long, userId: Long): Participant?
}
