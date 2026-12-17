// 使用统一请求实例，自动携带登录令牌
import request from '../utils/request.js'

// 根据用户名查询聊天对象的昵称和头像
export const getChatUser = (username) => {
  return request.get('/user/chat', {
    params: { username }
  })
}

// 查询两个账号之间的双向聊天记录
export const getChatHistory = (user1, user2) => {
  return request.get('/user/history', {
    params: {
      user1,
      user2
    }
  })
}

// 查询指定账号收到的未读消息总数
export const getUnreadCount = (username) => {
  return request.get('/user/unread', {
    params: { username }
  })
}

// 将指定发送者发给接收者的消息标记为已读
export const markChatAsRead = (fromUser, toUser) => {
  // 后端通过查询参数接收字段，因此请求体传 null
  return request.post('/user/mark-read', null, {
    params: {
      fromUser,
      toUser
    }
  })
}

// 批量查询聊天对象是否存在在线 WebSocket 连接
export const getChatOnlineStatus = (usernames) => {
  return request.get('/user/online-status', {
    params: {
      // 后端接收 List<String>，支持逗号分隔的查询参数
      usernames: usernames.join(',')
    }
  })
}