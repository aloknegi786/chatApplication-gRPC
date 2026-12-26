package com.alok.chat.repository

import com.alok.chat.entity.GroupMessage
import org.springframework.data.jpa.repository.JpaRepository

interface GroupMessageRepository : JpaRepository<GroupMessage, Long> {
  fun findAllByRoomIdOrderById(roomId: Long): List<GroupMessage>
}
