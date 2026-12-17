<template>
  <div class="chat-page">
    <!-- 左侧：当前页面打开过的私信对象 -->
    <aside class="chat-list">
      <div class="list-header">
        <h3>私信列表</h3>
      </div>

      <div class="chat-items">
        <button
          v-for="chat in chatList"
          :key="chat.username"
          class="chat-item"
          :class="{ active: currentChat?.username === chat.username }"
          type="button"
          :disabled="contactLoading"
          @click="selectChat(chat)"
        >
                    <!-- 容器用于将状态圆点定位到头像右下角 -->
          <div class="contact-avatar">
            <el-avatar :size="40" :src="chat.userPic" />

            <span
              class="online-dot"
              :class="{
                online:
                  connectionState === 'connected' &&
                  onlineStatus[chat.username] === true
              }"
              :title="getOnlineText(chat.username)"
              :aria-label="getOnlineText(chat.username)"
              role="img"
            ></span>
          </div>

          <div class="chat-info">
                       <div class="contact-name-row">
              <span class="nickname">{{ chat.nickname }}</span>
              <span class="contact-status">
                {{ getOnlineText(chat.username) }}
              </span>
            </div>
            <!-- 摘要与角标并排，长摘要省略时仍保留角标 -->
<div class="chat-preview">
  <div class="last-message">
    {{ chat.lastMessage || '暂无消息' }}
  </div>

  <!-- 没有未读消息时隐藏，超过99条显示99+ -->
  <span
    v-if="chat.unreadCount > 0"
    class="unread-count"
    :aria-label="`${chat.unreadCount} 条未读消息`"
  >
    {{ chat.unreadCount > 99 ? '99+' : chat.unreadCount }}
  </span>
</div>
          </div>
        </button>
      </div>
    </aside>

    <!-- 右侧：聊天对象、消息列表和输入区域 -->
    <section class="chat-area">
      <div v-if="contactLoading" class="empty-chat">
        正在加载聊天……
      </div>

      <div v-else-if="contactError" class="empty-chat">
        <el-empty :description="contactError">
          <el-button type="primary" @click="loadContact">
            重新加载
          </el-button>
        </el-empty>
      </div>

      <template v-else-if="currentChat">
                <div class="chat-header">
                    <!-- 对方的状态与自己连接是否正常分别展示 -->
          <div class="chat-title">
            <span>{{ currentChat.nickname }}</span>

            <span
              class="contact-status"
              :class="{
                online:
                  connectionState === 'connected' &&
                  onlineStatus[currentChat.username] === true
              }"
            >
              {{ getOnlineText(currentChat.username) }}
            </span>
          </div>

          <!-- 连接状态帮助区分“没输入内容”和“连接尚未建立” -->
          <span
            class="connection-status"
            :class="{ connected: connectionState === 'connected' }"
          >
            {{ connectionText }}
          </span>
        </div>

        <div ref="messageContainer" class="chat-messages">
          <p v-if="historyLoading" class="message-status">
            正在加载聊天记录……
          </p>

          <div v-else-if="historyError" class="message-status">
            <p>{{ historyError }}</p>
            <el-button @click="selectChat(currentChat)">
              重试
            </el-button>
          </div>

          <p v-else-if="messageList.length === 0" class="message-status">
            暂无聊天记录
          </p>

          <template v-else>
            <div
              v-for="message in messageList"
              :key="message.id"
              class="message-bubble"
              :class="{ self: message.isSelf }"
            >
              <el-avatar
                :size="32"
                :src="message.isSelf
                  ? userInfo.userPic || defaultAvatar
                  : currentChat.userPic"
              />

              <div class="message-wrapper">
                <!-- 使用文本插值，直接展示消息内容 -->
                <div class="message-content">
                  {{ message.content }}
                </div>

                <div class="message-time">
                  {{ formatTime(message.sendTime) }}
                </div>
              </div>
            </div>
          </template>
        </div>

        <!-- 保留原项目输入区域的布局，下一步接入实时发送 -->
        <div class="chat-input">
          <div class="input-tools">
            <el-icon><ChatRound /></el-icon>
          </div>

             <el-input
            v-model="messageContent"
            type="textarea"
            :rows="3"
            resize="none"
            placeholder="发送消息..."
            @keydown="handleMessageKeydown"
            @compositionstart="isComposing = true"
            @compositionend="isComposing = false"
          />

                    <!-- 告诉用户发送与换行的键盘操作 -->
          <p class="input-hint">
            Enter 发送，Shift + Enter 换行
          </p>
          <div class="send-btn">
                        <!-- 输入非空内容且连接可用时启用 -->
            <el-button
              type="primary"
              :disabled="!canSend"
              @click="sendMessage"
            >
              发送
            </el-button>
          </div>
        </div>
      </template>

      <div v-else class="empty-chat">
        <el-empty description="选择一个聊天" />
      </div>
    </section>
  </div>
</template>


<script setup>
// 离开页面时需要关闭连接、清理重连定时器
import { computed, nextTick, ref, watch, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ChatRound } from '@element-plus/icons-vue'

import { useTokenStore } from '../stores/token.js'
// 使用 dayjs 处理消息时间
import dayjs from 'dayjs'

// 加载中文语言包，让星期显示为“周一、周二”等
import 'dayjs/locale/zh-cn'
import { useUserInfoStore } from '../stores/userInfo.js'
import {
  getChatUser,
  getChatHistory,
  markChatAsRead,
  getChatOnlineStatus
} from '../api/chat.js'

const route = useRoute()
const userInfoStore = useUserInfoStore()

// WebSocket 连接也需要使用当前登录令牌
const tokenStore = useTokenStore()

// 当前登录账号可能稍后才加载完成，因此使用 computed 和 watch
const userInfo = computed(() => userInfoStore.info || {})

const defaultAvatar =
  'https://cube.elemecdn.com/3/7c/3ea6beec64369c2642b92c6726f1epng.png'

// 当前页面打开过的聊天对象，暂存于本次页面会话中
const chatList = ref([])
const currentChat = ref(null)

// 将刚刚产生消息的聊天移到列表顶部
const moveChatToTop = (username) => {
  const index = chatList.value.findIndex(
    (chat) => chat.username === username
  )

  // 未找到，或者已经位于第一项时，无需移动
  if (index <= 0) return

  // splice 返回被删除元素组成的数组，取出其中的聊天对象
  const [chat] = chatList.value.splice(index, 1)

  // 复用原来的对象，保留昵称、头像和消息摘要
  chatList.value.unshift(chat)
}

// 当前聊天记录、输入内容和消息容器
const messageList = ref([])
const messageContent = ref('')

// 记录中文输入法是否正在组合文字
// 拼音选词期间的回车，不应触发发送
const isComposing = ref(false)
const messageContainer = ref(null)

// 区分聊天对象查询和聊天历史查询的状态
const contactLoading = ref(false)
const contactError = ref('')
const historyLoading = ref(false)
const historyError = ref('')

// 防止快速切换对象时，旧请求覆盖新对象的数据
let contactRequestId = 0
let historyRequestId = 0

// 等待消息渲染到页面后，再滚动到底部
const scrollToBottom = async () => {
  await nextTick()

  const container = messageContainer.value
  if (container) {
    container.scrollTop = container.scrollHeight
  }
}

// 单独刷新聊天记录，不清空用户正在输入的草稿
const loadMessages = async (chat) => {
  const ownUsername = userInfo.value.username
  if (!ownUsername || !chat) return

  const requestId = ++historyRequestId
  historyLoading.value = true
  historyError.value = ''

  try {
    const response = await getChatHistory(ownUsername, chat.username)
    if (requestId !== historyRequestId) return

    const result = response.data

    if (result.code !== 200 || !Array.isArray(result.data)) {
      throw new Error(result.message || '聊天记录返回格式异常')
    }

    // 以数据库中的记录为准，同时判断消息属于哪一方
    messageList.value = result.data.map((message) => ({
      ...message,
      isSelf: message.fromUser === ownUsername
    }))

    chat.lastMessage = messageList.value.at(-1)?.content || ''

    // 标记“对方发给自己”的消息已读
    try {
      const readResponse = await markChatAsRead(chat.username, ownUsername)

      // 只处理当前请求，防止旧请求影响切换后的聊天
if (requestId === historyRequestId) {
  if (readResponse.data.code === 200) {
    // 后端确认标记成功后，再清除本地角标
    chat.unreadCount = 0
  } else {
    // 标记失败时保留角标，避免误显示为已读
    ElMessage.warning(
      readResponse.data.message || '标记已读失败'
    )
  }
}
    } catch {
      if (requestId === historyRequestId) {
        ElMessage.warning('消息已加载，但标记已读失败')
      }
    }
  } catch (error) {
    if (requestId !== historyRequestId) return

    historyError.value =
      error.response?.data?.message ||
      error.message ||
      '加载聊天记录失败'
  } finally {
    if (requestId === historyRequestId) {
      historyLoading.value = false
      await scrollToBottom()
    }
  }
}

// 手动切换对象时，才清空输入框和上一位用户的消息
const selectChat = async (chat) => {
  currentChat.value = chat
  messageList.value = []
  messageContent.value = ''

  await loadMessages(chat)
}

// 根据路由中的 username 查询聊天对象
const loadContact = async () => {
  const requestId = ++contactRequestId

  // 路由对象变化时，让尚未结束的历史请求失效
  historyRequestId += 1
  historyLoading.value = false
  historyError.value = ''
  currentChat.value = null
  messageList.value = []
  contactError.value = ''
  contactLoading.value = false

  const username = route.query.username
  const ownUsername = userInfo.value.username

  // 当前用户资料未加载，或没有指定对象时，先等待
  if (!ownUsername || typeof username !== 'string' || !username) return

  if (username === ownUsername) {
    contactError.value = '不能给自己发送私信'
    return
  }

  contactLoading.value = true

  try {
    const response = await getChatUser(username)
    if (requestId !== contactRequestId) return

    const result = response.data

    if (result.code !== 200) {
      throw new Error(result.message || '获取聊天对象失败')
    }

    // 当前后端返回用户数组，目标用户资料位于第一项
    const data = Array.isArray(result.data) ? result.data[0] : null
    if (!data) {
      throw new Error('未找到聊天对象')
    }

    let chat = chatList.value.find((item) => item.username === username)

    if (!chat) {
      chat = {
        // 当前查询接口不一定返回 username，使用路由中的账号
        username,
        nickname: data.nickname || username,
        userPic: data.userPic || defaultAvatar,
        lastMessage: '',

          // 记录本次页面内收到、尚未成功标记已读的消息数量
          unreadCount: 0
      }
      chatList.value.unshift(chat)
    } else {
      chat.nickname = data.nickname || username
      chat.userPic = data.userPic || defaultAvatar
    }

    await selectChat(chat)
  } catch (error) {
    if (requestId !== contactRequestId) return

    contactError.value =
      error.response?.data?.message ||
      error.message ||
      '获取聊天对象失败'
  } finally {
    if (requestId === contactRequestId) {
      contactLoading.value = false
    }
  }
}

// 路由对象或当前账号加载完成时，开始查询
watch(
  () => [route.query.username, userInfo.value.username],
  loadContact,
  { immediate: true }
)

// 根据消息日期，选择合适的时间显示格式
const formatTime = (value) => {
  // 没有时间时不显示，避免将空值误认为当前时间
  if (!value) return ''

  // 只给当前时间对象设置中文，不影响其他页面
  const messageTime = dayjs(value).locale('zh-cn')
  if (!messageTime.isValid()) return ''

  const now = dayjs()

  // 先统一到当天零点，再计算相差的自然日数
  // 例如今天凌晨查看昨晚的消息，也应该显示“昨天”
  const diffDays = now
    .startOf('day')
    .diff(messageTime.startOf('day'), 'day')

  // 今天：14:30
  if (diffDays === 0) {
    return messageTime.format('HH:mm')
  }

  // 昨天：昨天 14:30
  if (diffDays === 1) {
    return `昨天 ${messageTime.format('HH:mm')}`
  }

  // 相差 2～6 天：周三 14:30
  if (diffDays >= 2 && diffDays < 7) {
    return messageTime.format('ddd HH:mm')
  }

  // 更早但仍在今年：10-20 14:30
  if (diffDays >= 7 && messageTime.year() === now.year()) {
    return messageTime.format('MM-DD HH:mm')
  }

  // 往年的消息或异常的未来日期：2025-10-20 14:30
  return messageTime.format('YYYY-MM-DD HH:mm')
}

// 保存原生 WebSocket 对象，不放入响应式状态
let chatSocket = null
let reconnectTimer = null
let pageDisposed = false

// 页面展示的连接状态
const connectionState = ref('idle')
const connectionText = computed(() => {
  const texts = {
    idle: '等待用户资料',
    connecting: '正在连接',
    connected: '已连接',
    disconnected: '连接断开，正在重试'
  }

  return texts[connectionState.value]
})

// 只有连接成功、对象已选中且历史记录加载完成时，才允许发送
const canSend = computed(() => {
  return connectionState.value === 'connected' &&
    Boolean(currentChat.value) &&
    Boolean(messageContent.value.trim()) &&
    !contactLoading.value &&
    !historyLoading.value &&
    !historyError.value
})

// 接收对方发来的聊天消息
const handleIncomingMessage = async (packet) => {
  if (packet?.type !== 'chat') return

  const data = packet.data
  if (!data?.from || typeof data.content !== 'string') return

  let chat = chatList.value.find(
    (item) => item.username === data.from
  )

  // 收到当前列表中没有的用户消息时，获取对方昵称和头像
  if (!chat) {
    let profile = {}

    try {
      const response = await getChatUser(data.from)

      if (response.data.code === 200) {
        profile = response.data.data?.[0] || {}
      }
    } catch {
      // 资料暂时查询失败，也保留对方账号和消息摘要
    }

    if (pageDisposed) return

    // 等待请求期间可能又收到同一用户的消息，重新检查避免重复添加
    chat = chatList.value.find(
      (item) => item.username === data.from
    )

    if (!chat) {
      chat = {
        username: data.from,
        nickname: profile.nickname || data.from,
        userPic: profile.userPic || defaultAvatar,
        lastMessage: '',

// 记录本次页面内收到、尚未成功标记已读的消息数量
unreadCount: 0
      }
      chatList.value.unshift(chat)
    }
  }

  chat.lastMessage = data.content
  // 每收到一条消息就增加计数
// 当前打开的聊天，会在下面加载记录并成功标记已读后清零
chat.unreadCount = (chat.unreadCount || 0) + 1
  // 收到新消息后，将对应的聊天移到列表顶部
moveChatToTop(chat.username)

  // 当前正在与该用户聊天时，查询最新记录
  // 后端先保存数据库再推送，所以能从历史接口读取到新消息
  if (currentChat.value?.username === data.from) {
    await loadMessages(currentChat.value)
  }
}

// 关闭旧连接，主动关闭时不触发自动重连
const closeChatConnection = () => {
  window.clearTimeout(reconnectTimer)
  reconnectTimer = null

  if (chatSocket) {
    chatSocket.onopen = null
    chatSocket.onmessage = null
    chatSocket.onerror = null
    chatSocket.onclose = null

    chatSocket.close()
    chatSocket = null
  }
}

// 使用当前账号建立聊天连接
const connectChat = (username) => {
  closeChatConnection()

 if (pageDisposed || !username || !tokenStore.token) {
    connectionState.value = 'idle'
    return
  }

  connectionState.value = 'connecting'

  // 根据网页协议选择 ws 或 wss，并通过刚配置的 Vite 代理连接后端
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
 // 账号由后端从 token 中解析，不再只传用户名建立连接
const params = new URLSearchParams({
  token: tokenStore.token
})

const url = `${protocol}//${window.location.host}/ws/chat?${params}`

  const socket = new WebSocket(url)
  chatSocket = socket

  socket.onopen = () => {
    if (chatSocket !== socket || pageDisposed) return

    connectionState.value = 'connected'

    // 断线期间可能产生新消息，连接恢复后重新读取
    if (currentChat.value) {
      void loadMessages(currentChat.value)
    }
  }

  socket.onmessage = async (event) => {
    if (chatSocket !== socket || pageDisposed) return

    try {
      const packet = JSON.parse(event.data)

      // 同时兼容单条消息和消息数组
      const packets = Array.isArray(packet) ? packet : [packet]

            for (const item of packets) {
        // 后端通过 type 区分用户状态广播和聊天消息
          if (item?.type === 'status') {
      // 更新聊天对象的在线状态
      handleOnlineStatus(item)
    } else if (item?.type === 'chat') {
      // 接收对方的新消息
      await handleIncomingMessage(item)
    } else if (item?.type === 'sent') {
      // 后端确认保存成功后，读取数据库中的真实消息
      if (currentChat.value?.username === item.data?.to) {
        await loadMessages(currentChat.value)
      }
    } else if (item?.type === 'error') {
      // 显示参数错误、保存失败等具体原因
      ElMessage.error(item.data?.message || '消息发送失败')
    }
      }
    } catch (error) {
      console.error('处理聊天消息失败：', error)
    }
  }

  // 连接发生错误时，只更新提示状态
socket.onerror = () => {
  if (chatSocket !== socket || pageDisposed) return

  connectionState.value = 'disconnected'

  console.error('聊天连接异常，请检查后端和 /ws 代理')
}

// 连接关闭后，才能通过 event.code 判断关闭原因
socket.onclose = (event) => {
  if (chatSocket !== socket || pageDisposed) return

  connectionState.value = 'disconnected'

  // 后端使用 1008 表示身份验证失败
  // 清理失效登录状态，并停止使用旧令牌重连
  if (event.code === 1008) {
    ElMessage.warning('登录状态已失效，请重新登录')

    tokenStore.removeToken()
    userInfoStore.removeInfo()
    return
  }

  // 一般连接中断时，等待三秒后使用当前账号重新连接
  reconnectTimer = window.setTimeout(() => {
    connectChat(userInfo.value.username)
  }, 3000)
}
}

// 账号或令牌变化时关闭旧连接，再使用当前身份连接
watch(
  () => [userInfo.value.username, tokenStore.token],
  ([username]) => connectChat(username),
  { immediate: true }
)
// 离开聊天页面时停止重连，并关闭连接
onBeforeUnmount(() => {
  pageDisposed = true

  // 让尚未结束的 HTTP 查询结果失效
  contactRequestId += 1
  historyRequestId += 1

  closeChatConnection()
})


// 按后端要求，生成本地日期时间字符串
const createMessageTime = () => {
  const date = new Date()
  const pad = (value) => String(value).padStart(2, '0')

  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

// 点击发送，将消息交给 WebSocket
const sendMessage = async () => {
  if (!canSend.value) return

  // 发送前再次检查底层连接，避免状态刚好发生变化
  if (!chatSocket || chatSocket.readyState !== WebSocket.OPEN) {
    ElMessage.warning('聊天连接尚未建立，请稍后重试')
    return
  }

  const content = messageContent.value.trim()

  // 与后端的 150 字符限制保持一致，允许中文和表情
if ([...content].length > 150) {
  ElMessage.warning('消息内容不能超过150个字符')
  return
}
  const sendTime = createMessageTime()
  const chat = currentChat.value

  try {
    chatSocket.send(JSON.stringify({
      type: 'chat',
      data: {
        to: chat.username,
        content,
        time: sendTime
      }
    }))

    
// 更新左侧聊天摘要
chat.lastMessage = content

// 与原项目一致，刚发送消息的聊天排在最前面
moveChatToTop(chat.username)

// 发送后清空输入框
messageContent.value = ''

    await scrollToBottom()
  } catch (error) {
    console.error('发送私信失败：', error)
    ElMessage.error('发送失败，请检查连接后重试')
  }
}

// 原项目支持回车发送，这里使用 Vue 3 的事件写法
const handleMessageKeydown = (event) => {
  if (event.key !== 'Enter') return

  // 中文输入法选词时，交给输入法处理
  // keyCode 229 用于兼容部分浏览器的输入法事件
  if (
    isComposing.value ||
    event.isComposing ||
    event.keyCode === 229
  ) {
    return
  }

  // 带修饰键的回车不触发发送
  // Shift + Enter 保留文本框默认的换行行为
  if (
    event.shiftKey ||
    event.ctrlKey ||
    event.altKey ||
    event.metaKey
  ) {
    return
  }

  // 普通回车用于发送，阻止文本框同时插入换行
  event.preventDefault()

  // 按住回车不重复发送；连接和内容仍由 canSend 检查
  if (event.repeat || !canSend.value) return

  // 与点击“发送”按钮复用同一个函数
  sendMessage()
}


// 按账号保存在线状态，例如：{ 'demo-user': true }
const onlineStatus = ref({})

// 用请求编号阻止旧查询覆盖新的状态
let onlineRequestId = 0

// 批量查询左侧所有聊天对象的在线状态
const refreshOnlineStatus = async () => {
  const usernames = chatList.value.map((chat) => chat.username)
  if (!usernames.length) return

  const requestId = ++onlineRequestId

  try {
    const response = await getChatOnlineStatus(usernames)

    // 已切换对象、收到更新状态或离开页面时，忽略旧查询
    if (requestId !== onlineRequestId || pageDisposed) return

    const result = response.data

    if (result.code !== 200 || !result.data) {
      throw new Error(result.message || '获取在线状态失败')
    }

    // 合并查询结果，保留其他已知用户的状态
    onlineStatus.value = {
      ...onlineStatus.value,
      ...result.data
    }
  } catch (error) {
    // 查询失败时保留现有状态，避免把接口异常误认为用户离线
    console.error('获取在线状态失败：', error)
  }
}

// 接收后端广播的用户上线、离线消息
const handleOnlineStatus = (packet) => {
  const data = packet.data

  if (
    !data?.username ||
    typeof data.online !== 'boolean'
  ) return

  // 广播比尚未返回的 HTTP 查询更新，让旧查询失效
  onlineRequestId += 1

  onlineStatus.value = {
    ...onlineStatus.value,
    [data.username]: data.online
  }
}

// 页面展示的文字，未知状态不能直接当成离线
const getOnlineText = (username) => {
  if (connectionState.value !== 'connected') {
    return '状态未知'
  }

  const status = onlineStatus.value[username]

  if (status === true) return '在线'
  if (status === false) return '离线'
  return '状态未知'
}

// 连接恢复或聊天对象变化时立即查询，并每隔30秒校准
watch(
  () => [
    connectionState.value,
    ...chatList.value.map((chat) => chat.username)
  ],
  (_value, _oldValue, onCleanup) => {
    if (connectionState.value !== 'connected') {
      onlineStatus.value = {}
      return
    }

    void refreshOnlineStatus()

    const timer = window.setInterval(refreshOnlineStatus, 30000)

    // 重新执行监听或组件卸载时，清理上一轮定时器
    onCleanup(() => {
      window.clearInterval(timer)
      onlineRequestId += 1
    })
  },
  { immediate: true }
)

</script>


<style scoped>
/* 扣除已有导航栏和上下外边距，让消息区在内部滚动 */
.chat-page {
  display: flex;
  height: calc(100vh - 104px);
  min-height: 480px;
  margin: 20px;
  overflow: hidden;
  border-radius: 8px;
  background: #fff;
  color: #18191c;
  box-shadow: 0 2px 12px rgb(0 0 0 / 10%);
}

/* 与原项目一致，左侧会话列表宽度固定 */
.chat-list {
  display: flex;
  flex-direction: column;
  flex: 0 0 280px;
  border-right: 1px solid #e3e5e7;
}

.list-header {
  padding: 16px;
  border-bottom: 1px solid #e3e5e7;
}

.list-header h3 {
  margin: 0;
  font-size: 16px;
}

.chat-items {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

/* 会话项中的头像和文字横向排列 */
.chat-item {
  display: flex;
  align-items: center;
  gap: 12px;
  box-sizing: border-box;
  width: 100%;
  padding: 16px;
  border: 0;
  background: #fff;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.chat-item:hover {
  background: #f6f7f8;
}

.chat-item.active {
  background: #f0f1f2;
}

.chat-item :deep(.el-avatar) {
  flex-shrink: 0;
}

.chat-info {
  flex: 1;
  min-width: 0;
}

.nickname {
  margin-bottom: 4px;
  color: #18191c;
  font-size: 14px;
  font-weight: 500;
}

.last-message {
  overflow: hidden;
  color: #61666d;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 摘要占据剩余宽度，角标固定显示在右侧 */
.chat-preview {
  display: flex;
  align-items: center;
  gap: 8px;
}

.chat-preview .last-message {
  flex: 1;
  min-width: 0;
}

/* 与原项目一致的粉色未读数量角标 */
.unread-count {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  min-width: 18px;
  height: 18px;
  padding: 0 6px;
  border-radius: 9px;
  background: #fb7299;
  color: #fff;
  font-size: 12px;
  line-height: 1;
}

/* 右侧消息区使用剩余宽度 */
.chat-area {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
}

.chat-header {
  padding: 16px;
  border-bottom: 1px solid #e3e5e7;
  font-size: 14px;
  font-weight: 500;
}

/* 高度不足时只滚动消息列表，保留标题和输入区域 */
.chat-messages {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 16px;
  min-height: 0;
  padding: 20px;
  overflow-y: auto;
}

.message-status {
  align-self: center;
  color: #9499a0;
  font-size: 14px;
  text-align: center;
}

/* 默认消息在左侧，自己的消息在右侧 */
.message-bubble {
  display: flex;
  align-self: flex-start;
  gap: 8px;
  max-width: 70%;
}

.message-bubble.self {
  flex-direction: row-reverse;
  align-self: flex-end;
}

.message-bubble :deep(.el-avatar) {
  flex-shrink: 0;
}

.message-wrapper {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.message-bubble.self .message-wrapper {
  align-items: flex-end;
}

.message-content {
  padding: 10px 16px;
  border-radius: 12px;
  background: #f6f7f8;
  color: #18191c;
  font-size: 14px;
  line-height: 1.5;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.message-bubble.self .message-content {
  background: #fb7299;
  color: #fff;
}

.message-time {
  padding: 0 4px;
  color: #9499a0;
  font-size: 12px;
}

/* 底部输入区域 */
.chat-input {
  padding: 16px;
  border-top: 1px solid #e3e5e7;
}

.input-tools {
  margin-bottom: 8px;
  color: #61666d;
}

.chat-input :deep(.el-textarea__inner) {
  padding: 12px;
  border-radius: 8px;
  font-size: 14px;
}

.send-btn {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.empty-chat {
  display: flex;
  flex: 1;
  align-items: center;
  justify-content: center;
  color: #61666d;
  font-size: 14px;
}

:deep(.el-button--primary) {
  border-color: #fb7299;
  background: #fb7299;
}

/* 聊天对象和连接状态分别放在标题栏两侧 */
.chat-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.connection-status {
  color: #9499a0;
  font-size: 12px;
}

.connection-status.connected {
  color: #67c23a;
}

/* 头像保持固定尺寸，状态点定位在右下角 */
.contact-avatar {
  position: relative;
  flex-shrink: 0;
  width: 40px;
  height: 40px;
}

.online-dot {
  position: absolute;
  right: 0;
  bottom: 0;
  box-sizing: content-box;
  width: 8px;
  height: 8px;
  border: 2px solid #fff;
  border-radius: 50%;
  background: #bbb;
}

/* 与原项目一致，绿色表示聊天连接在线 */
.online-dot.online {
  background: #00c853;
}

.contact-name-row,
.chat-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.contact-name-row {
  margin-bottom: 4px;
}

.contact-name-row .nickname {
  min-width: 0;
  margin: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.contact-status {
  flex-shrink: 0;
  color: #9499a0;
  font-size: 12px;
}

.contact-status.online {
  color: #00a854;
}


/* 输入操作提示，不影响原有发送按钮布局 */
.input-hint {
  margin: 8px 0 0;
  color: #9499a0;
  font-size: 12px;
}
</style>