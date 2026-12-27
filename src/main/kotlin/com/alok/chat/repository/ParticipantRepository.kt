package com.alok.chat.repository

import com.alok.chat.entity.Participant
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional

interface ParticipantRepository : JpaRepository<Participant, Long> {
  fun findAllByRoomIdOrderById(roomId: Long): List<Participant>

  fun findByRoomIdAndUserId(roomId: Long, userId: Long): Participant?

  @Transactional
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
    """
    update Participant p set p.lastDeliveredId = :upTo
    where p.room.id = :roomId and p.user.id = :userId and p.lastDeliveredId < :upTo
    """,
  )
  fun advanceDelivered(
    @Param("roomId") roomId: Long,
    @Param("userId") userId: Long,
    @Param("upTo") upTo: Long,
  ): Int

  @Transactional
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
    """
    update Participant p set p.lastReadId = :upTo,
      p.lastDeliveredId = case when p.lastDeliveredId < :upTo then :upTo else p.lastDeliveredId end
    where p.room.id = :roomId and p.user.id = :userId and p.lastReadId < :upTo
    """,
  )
  fun advanceRead(
    @Param("roomId") roomId: Long,
    @Param("userId") userId: Long,
    @Param("upTo") upTo: Long,
  ): Int
}
