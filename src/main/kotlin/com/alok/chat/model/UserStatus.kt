package com.alok.chat.model

import com.alok.chat.proto.UserInfo
import com.alok.chat.proto.userInfo

data class UserStatus(val username: String, val online: Boolean) {
  fun toProto(): UserInfo = userInfo {
    username = this@UserStatus.username
    online = this@UserStatus.online
  }
}
