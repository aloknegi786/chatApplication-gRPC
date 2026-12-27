package com.alok.chat.repository

import com.alok.chat.entity.Room
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface RoomRepository : JpaRepository<Room, Long> {
  @Query("select p.room from Participant p where p.user.id = :userId order by p.room.id")
  fun findAllByMember(@Param("userId") userId: Long): List<Room>

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from Room r where r.id = :id")
  fun lockById(@Param("id") id: Long): Room?
}
