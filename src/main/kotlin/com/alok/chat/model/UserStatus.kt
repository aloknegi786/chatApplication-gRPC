package com.alok.chat.model

import com.alok.chat.proto.UserInfo
import com.alok.chat.proto.userInfo
import java.time.Instant

data class UserStatus(val username: String, val online: Boolean, val lastSeen: Instant?) {
  fun toProto(): UserInfo = userInfo {
    username = this@UserStatus.username
    online = this@UserStatus.online
    lastSeenMs = this@UserStatus.lastSeen?.toEpochMilli() ?: 0
  }
}
