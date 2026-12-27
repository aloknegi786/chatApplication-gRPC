package com.alok.chat.repository

import com.alok.chat.entity.GroupMessage
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface GroupMessageRepository : JpaRepository<GroupMessage, Long> {
  fun findAllByRoomIdOrderById(roomId: Long): List<GroupMessage>

  @Query("select coalesce(max(g.id), 0) from GroupMessage g where g.room.id = :roomId")
  fun latestId(@Param("roomId") roomId: Long): Long

  @Query(
    """
    select g from GroupMessage g
    where g.room.id = :roomId and (:beforeId = 0L or g.id < :beforeId)
    order by g.id desc
    """,
  )
  fun findPage(
    @Param("roomId") roomId: Long,
    @Param("beforeId") beforeId: Long,
    pageable: Pageable,
  ): List<GroupMessage>

  @Query("select distinct g.sender.username from GroupMessage g where g.room.id = :roomId")
  fun findSenderUsernames(@Param("roomId") roomId: Long): List<String>

  @Query(
    """
    select g from GroupMessage g join Participant p on p.room = g.room
    where p.user.id = :userId and g.id > p.lastDeliveredId
    order by g.id
    """,
  )
  fun findUndelivered(@Param("userId") userId: Long): List<GroupMessage>
}
