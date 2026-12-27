package com.alok.chat.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate

/** Runs blocking JPA work on the IO dispatcher inside one transaction. */
@Component
class DbTransaction(private val tx: TransactionTemplate) {
  suspend fun <T : Any> run(block: () -> T): T =
    withContext(Dispatchers.IO) { requireNotNull(tx.execute { block() }) }
}
