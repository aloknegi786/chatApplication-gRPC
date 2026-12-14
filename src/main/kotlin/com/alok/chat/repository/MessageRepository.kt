package com.alok.chat.repository

import com.alok.chat.entity.StoredMessage
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface MessageRepository : JpaRepository<StoredMessage, Long> {
  @Query(
    """
    select m from StoredMessage m
    where (m.sender = :a and m.recipient = :b) or (m.sender = :b and m.recipient = :a)
    order by m.sentAt, m.id
    """,
  )
  fun findConversation(@Param("a") a: String, @Param("b") b: String): List<StoredMessage>
}
