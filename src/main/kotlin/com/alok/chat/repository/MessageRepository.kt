package com.alok.chat.repository

import com.alok.chat.entity.StoredMessage
import java.time.Instant
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Transactional

interface MessageRepository : JpaRepository<StoredMessage, Long> {
  @Query(
    "select m from StoredMessage m where m.receiver.id = :userId and m.deliveredAt is null order by m.id",
  )
  fun findUndelivered(@Param("userId") userId: Long): List<StoredMessage>

  @Query(
    """
    select m from StoredMessage m
    where ((m.sender.id = :a and m.receiver.id = :b) or (m.sender.id = :b and m.receiver.id = :a))
      and (:beforeId = 0L or m.id < :beforeId)
    order by m.id desc
    """,
  )
  fun findPage(
    @Param("a") a: Long,
    @Param("b") b: Long,
    @Param("beforeId") beforeId: Long,
    pageable: Pageable,
  ): List<StoredMessage>

  @Transactional
  @Modifying
  @Query(
    "update StoredMessage m set m.deliveredAt = :at where m.id in :ids and m.deliveredAt is null",
  )
  fun markDelivered(@Param("ids") ids: Collection<Long>, @Param("at") at: Instant): Int

  @Transactional
  @Modifying
  @Query(
    """
    update StoredMessage m set m.readAt = :at, m.deliveredAt = coalesce(m.deliveredAt, :at)
    where m.id in :ids and m.readAt is null
    """,
  )
  fun markRead(@Param("ids") ids: Collection<Long>, @Param("at") at: Instant): Int
}
