package com.alok.chat.model

import com.alok.chat.proto.ServerEvent
import com.alok.chat.proto.connected
import com.alok.chat.proto.presenceChanged
import com.alok.chat.proto.serverEvent
import java.time.Instant

/** Something the server pushes to a connected client over its `Connect` stream. */
sealed interface ChatEvent {
  fun toProto(): ServerEvent

  /** Always the first event of a stream. */
  data class Connected(val sessionId: String) : ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      connected = connected { sessionId = this@Connected.sessionId }
    }
  }

  data class PresenceChanged(val username: String, val online: Boolean, val lastSeen: Instant?) :
    ChatEvent {
    override fun toProto(): ServerEvent = serverEvent {
      presenceChanged = presenceChanged {
        username = this@PresenceChanged.username
        online = this@PresenceChanged.online
        lastSeenMs = this@PresenceChanged.lastSeen?.toEpochMilli() ?: 0
      }
    }
  }
}
