<template>
  <main class="detail-page">
    <!-- 加载中：请求还没返回时显示 -->
    <p v-if="loading">正在加载视频详情...</p>
    <!-- 请求失败时显示错误信息 -->
    <p v-else-if="errorMessage">{{ errorMessage }}</p>
    <!-- 加载成功：展示视频标题和内容 -->
    <!-- 加载成功后，显示播放器和视频信息 -->
<!-- 视频数据存在时，才渲染播放器和详情内容 -->
<template v-else-if="video">
  <div class="detail-layout" :class="{ 'is-collapsed': isCollapsed }">
    <!-- 左侧播放器和视频信息 -->
    <section class="player-section">
      <!-- 使用浏览器自带播放器播放当前视频 -->
      <VideoPlayer
          :video-url="video.videoUrl"
          :poster="video.cover"
          :title="video.title"
          :video-id="video.id"
          :is-collapsed="isCollapsed"
          @toggle-collapse="isCollapsed = $event"
        />

      <!-- 播放器下方的视频标题和简介 -->
      <div class="video-meta">
        <!-- 视频标题 -->
    <h1 class="video-title">{{ video.title }}</h1>

      <!-- 播放量和发布时间，结构对应原项目 -->
        <div class="video-stats">
          <span>{{ video.viewCount || '暂无' }}播放</span>
          <span class="bullet">·</span>
          <span>发布于 {{ formatDate(video.createTime) }}</span>
        </div>
    <!-- 视频互动按钮区域，对应原项目的点赞、收藏和投币 -->
    <div class="video-actions">
      <!-- 点赞按钮 -->
      <!-- 请求成功后，根据真实点赞状态切换高亮和按钮说明 -->
<!-- 模板使用函数外部解构得到的点赞变量 -->
<button
  class="action-btn"
  type="button"
  :class="{ 'is-active': isLiked === true }"
  :disabled="likeLoading"
  :aria-pressed="isLiked === true"
  :title="isLiked === true ? '取消点赞' : '点赞'"
  @click="toggleLike"
>
  <img :src="LikeIcon" class="action-icon" alt="点赞">
  <span>{{ video.likesCount || 0 }}</span>
</button>

      <!-- 收藏成功后复用已有的蓝色高亮样式 -->
<button
  class="action-btn"
  type="button"
  :class="{ 'is-active': isFavorited === true }"
  :disabled="favoriteLoading"
  :aria-pressed="isFavorited === true"
  :title="isFavorited === true ? '取消收藏' : '收藏'"
  @click="toggleFavorite"
>
  <img :src="StarIcon" class="action-icon" alt="收藏">
  <span>{{ video.favoriteCount || 0 }}</span>
</button>

      <!-- 投币按钮 -->
      <button
        class="action-btn"
        :class="{ 'is-active': isCoined === true }"
        type="button"
        :disabled="coinLoading || isCoined === true"
        :aria-pressed="isCoined === true"
        :title="isCoined === true ? '已投币' : '投币'"
        @click="submitCoin"
      >
        <img :src="CoinIcon" class="action-icon" alt="投币">
        <span>{{ video.coinCount || 0 }}</span>
      </button>
    </div>
        <!-- 视频简介 -->
        <!-- 视频简介卡片 -->
  <div class="video-description">
    <!-- 简介标题 -->
    <div class="description-header">
      <span>视频简介</span>
    </div>

    <!-- 简介正文 -->
    <div class="description-content">
      {{ video.content || '暂无简介' }}
    </div>
</div>
      </div>
            <!-- 评论区，结构参考原项目播放页 -->
      <section class="comment-section">
        <!-- 评论区标题 -->
        <div class="comment-header">
          <h2>评论 {{ comments.length }}</h2>
        </div>

        <!-- 评论输入区域 -->
        <div class="comment-input-area">
        <!-- 与原项目一致，评论输入区显示当前登录用户的头像 -->
<el-avatar
  :size="52"
  :src="isLoggedIn ? userInfo.userPic : ''"
>
  <!-- 未设置头像或图片加载失败时，使用昵称首字作为占位 -->
  {{
    isLoggedIn
      ? (userInfo.nickname || '用户').slice(0, 1)
      : '未登录'
  }}
</el-avatar>

          <div class="input-wrapper">
            <!-- 评论输入框 -->
            <el-input
              v-model="commentContent"
              type="textarea"
              :rows="3"
              maxlength="300"
              show-word-limit
              resize="none"
              placeholder="发一条友善的评论"
            />

            <!-- 评论发布按钮 -->
            <!-- 评论工具栏 -->
      <div class="comment-tools">
        <!-- 表情按钮 -->
        <div
          class="emoji-picker"
          @click="toggleEmojiPicker"
        >
          <el-icon>
            <ChatRound />
          </el-icon>

          <span>表情</span>

          <!-- 表情选择面板 -->
          <EmojiPicker
            :visible="showEmojiPicker"
            :position="emojiPosition"
            @select="insertEmoji"
          />
        </div>

        <!-- 提交期间显示加载状态，列表刷新时也暂时禁止发布 -->
          <el-button
            type="primary"
            :loading="commentSubmitting"
            :disabled="!commentContent.trim() || commentsLoading"
            @click="submitComment"
          >
            发布评论
          </el-button>
      </div>
          </div>
        </div>

        <!-- 评论加载状态 -->
        <p v-if="commentsLoading && commentThreads.length === 0" class="comment-empty">
          正在加载评论...
        </p>

        <!-- 没有评论时的提示 -->
        <p v-else-if="commentThreads.length === 0" class="comment-empty">
          暂无评论
        </p>

        <!-- 评论列表 -->
        <div v-else class="comment-list">
          <div
            v-for="comment in commentThreads"
            :key="comment.id"
            class="comment-item"
          >
            <!-- 评论用户头像 -->
            <el-avatar :size="48" :src="comment.userPic">
              {{ comment.nickname ? comment.nickname.slice(0, 1) : 'U' }}
            </el-avatar>

            <div class="comment-content">
              <!-- 评论用户昵称 -->
              <div class="comment-user">
                  {{ comment.nickname || '未知用户' }}

                  <!-- 评论用户是当前视频作者时显示 UP 主标识 -->
                  <UploaderIcon
                    v-if="String(comment.userId) === String(video.userId)"
                  />
                </div>

              <!-- 评论正文 -->
              <div class="comment-text">
                {{ comment.content }}
              </div>

              <!-- 评论时间、点赞和回复入口 -->
              <div class="comment-info">
                <span>{{ formatDate(comment.createTime) }}</span>

                <!-- 评论点赞数和回复入口 -->
                <div class="comment-actions">
                  <!-- 显示评论点赞数量 -->
                  <span class="comment-action">赞 {{ comment.likeCount || 0 }}</span>

                  <!-- 点击后展开或收起回复输入框 -->
                  <button
                    class="comment-action"
                    type="button"
                    @click="toggleReply(comment.id)"
                  >
                    回复
                  </button>
                </div>
              </div>

              <!-- 已发布的回复，显示在所属评论下方 -->
<div v-if="comment.replies.length" class="reply-list">
  <div
    v-for="reply in comment.replies"
    :key="reply.id"
    class="reply-item"
  >
    <!-- 回复者头像 -->
    <el-avatar :size="32" :src="reply.userPic">
      {{ (reply.nickname || '用户').slice(0, 1) }}
    </el-avatar>

    <div class="reply-body">
      <!-- 回复者昵称，以及视频作者标识 -->
      <div class="comment-user">
        {{ reply.nickname || '未知用户' }}

        <UploaderIcon
          v-if="String(reply.userId) === String(video.userId)"
        />
      </div>

      <!-- 回复正文使用文本插值展示 -->
      <div class="comment-text">
        {{ reply.content }}
      </div>

      <div class="comment-info">
        <span>{{ formatDate(reply.createTime) }}</span>
      </div>
    </div>
  </div>
</div>
              <!-- 当前评论的回复输入区域 -->
                  <!-- 当前评论的回复输入区域 -->
<div
  v-if="replyingCommentId === comment.id"
  class="reply-form"
>
  <el-input
    v-model="replyContent"
    type="textarea"
    :rows="2"
    maxlength="300"
    resize="none"
    :disabled="replySubmitting"
    placeholder="回复这条评论"
  />

  <div class="reply-tools">
    <!-- 替换原来“回复提交功能暂未接入”的提示 -->
    <span>
      {{ replySubmitting ? '正在发布…' : '回复将显示在这条评论下方' }}
    </span>

    <div class="reply-buttons">
      <el-button
        size="small"
        :disabled="replySubmitting"
        @click="toggleReply(comment.id)"
      >
        收起
      </el-button>

      <!-- 提交期间显示等待状态，防止重复点击 -->
      <el-button
        type="primary"
        size="small"
        :loading="replySubmitting"
        :disabled="!replyContent.trim() || commentsLoading"
        @click="submitReply"
      >
        发布回复
      </el-button>
    </div>
  </div>
</div>
            </div>
          </div>
        </div>
      </section>
    </section>

    <!-- 右侧 UP 主信息卡片 -->
    <!-- 右侧区域，顺序对应原项目 -->
<aside class="recommend-section">
  <!-- UP 主信息卡片 -->
  <section class="uploader-card">
    <!-- UP 主头像、昵称和身份 -->
    <div class="uploader-header">
      <el-avatar
        :size="52"
        :src="video.userPic"
        @click="goToUserHome"
      >
        {{ video.nickname ? video.nickname.slice(0, 1) : 'U' }}
    </el-avatar>

      <div class="uploader-text">
        <strong @click="goToUserHome">
        {{ video.nickname || '未知UP主' }}
      </strong>
        <span>UP主</span>
      </div>
    </div>

    <!-- UP 主简介 -->
    <p class="uploader-description">
      {{ video.introduction || '这个UP主很懒，还没有添加简介~' }}
    </p>

      <!-- 不是自己的视频时显示关注按钮，点击后再判断登录状态 -->
<!-- 容器同时包住按钮和菜单，鼠标移动到菜单时不会立即关闭 -->
<div
  v-if="!isOwnVideo"
  class="follow-btn-wrapper"
  @mouseenter="handleFollowMouseEnter"
  @mouseleave="handleFollowMouseLeave"
>
  <!-- 未关注时点击执行关注，已关注时通过下方菜单取消 -->
  <button
    class="follow-button"
    :class="{ 'is-followed': isFollowed }"
    :disabled="followLoading"
    type="button"
    @click="!isFollowed && toggleFollow()"
  >
    <img
      :src="isFollowed ? FollowedIcon : FollowIcon"
      class="follow-icon"
      alt=""
    >

    {{ followLoading ? '处理中...' : isFollowed ? '已关注' : '关注' }}
  </button>

  <!-- 只有已关注且鼠标移入时才显示 -->
  <button
    v-show="isFollowed && showUnfollow"
    class="unfollow-dropdown"
    :disabled="followLoading"
    type="button"
    @click="toggleFollow"
  >
    <el-icon><Close /></el-icon>
    {{ followLoading ? '处理中...' : '取消关注' }}
  </button>
</div>

            <!-- 进入与视频作者的私信页面 -->
      <button
        v-if="!isOwnVideo"
        class="message-button"
        type="button"
        @click="goToChat"
      >
        私信
      </button>
  </section>

  <!-- 原项目中的弹幕列表 -->
  <DanmakuList :video-id="videoId" />

  <!-- 相关推荐区域 -->
  <section class="recommendations">
    <h2 class="recommendations-title">相关推荐</h2>

    <p
      v-if="recommendedVideos.length === 0"
      class="empty-recommendations"
    >
      暂无相关推荐
    </p>

    <router-link
      v-for="item in recommendedVideos"
      :key="item.id"
      class="recommend-item"
      :to="{ name: 'video-detail', params: { id: item.id } }"
    >
      <img
        class="recommend-cover"
        :src="item.cover"
        :alt="item.title"
      >

      <div class="recommend-info">
        <h3>{{ item.title }}</h3>
        <p>{{ item.nickname || '未知UP主' }}</p>
      </div>
    </router-link>
  </section>
</aside>
  </div>
</template>
    <!-- 返回首页链接 -->
    <router-link to="/">返回首页</router-link>
  </main>
</template>


<script setup>
// 导入响应式数据、生命周期和计算属性
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
// 导入当前用户资料状态
import { useUserInfoStore } from '../stores/userInfo.js'

// 与顶部导航使用同一个事件实例
import eventBus from '../utils/eventBus.js'

// 导入原项目使用的视频互动接口
import {
  getVideoInteraction,
  toggleVideoInteraction,
  coinVideo
} from '../api/userVideo.js'

// 导入关注状态查询和关注操作接口
import { getUserFollow, setUserFollow } from '../api/user.js'

// 导入登录令牌状态
import { useTokenStore } from '../stores/token.js'

// 导入路由对象
import { useRoute, useRouter } from 'vue-router'

// 导入视频接口
import { getVideoDetail, getVideoList } from '../api/video.js'

// 导入原项目的弹幕列表组件
import DanmakuList from '../components/video/DanmakuList.vue'
// 导入评论列表和发布评论接口
import { getComments, addComment, addReply } from '../api/comments.js'

// 导入 Element Plus 的消息提示
import { ElMessage } from 'element-plus'

// 导入原项目的点赞、收藏和投币图标
import LikeIcon from '../assets/iconsvg/like.svg'
import StarIcon from '../assets/iconsvg/star.svg'
import CoinIcon from '../assets/iconsvg/投币.svg'

// 导入表情选择组件
import EmojiPicker from '../components/EmojiPicker.vue'

// 导入评论表情图标和取消关注的叉号图标
import { ChatRound, Close } from '@element-plus/icons-vue'

// 原项目关注按钮使用的图标
import FollowIcon from '../assets/iconsvg/关注.svg'
import FollowedIcon from '../assets/iconsvg/取消关注.svg'
import UploaderIcon from '../components/icons/UploaderIcon.vue'

// 导入原项目使用的 ArtPlayer 播放器组件
import VideoPlayer from '../components/video/VideoPlayer.vue'

// 与搜索结果页共用原项目的相对时间显示规则
import { formatDate } from '../utils/format.js'
// 管理浏览器标签页标题
import { useTitle } from '@vueuse/core'

// 保存播放器是否处于全屏布局
const isCollapsed = ref(false)

const route = useRoute() // 当前路由对象，用来读取 URL 中的 :id
const router = useRouter()
// 获取当前用户资料状态
const userInfoStore = useUserInfoStore()

// 将当前用户资料提供给模板
const userInfo = computed(() => userInfoStore.info)


// 获取当前登录令牌状态
const tokenStore = useTokenStore()

// 判断当前用户是否已登录
const isLoggedIn = computed(() => Boolean(tokenStore.token))

// 保存当前用户是否关注了视频作者
const isFollowed = ref(false)

// 保存关注请求的加载状态
const followLoading = ref(false)

// 区分先后发出的关注状态查询，只接受最新一次的结果
let latestFollowRequest = 0
// 控制“取消关注”菜单是否显示
const showUnfollow = ref(false)

// 鼠标移出后延迟关闭，方便从按钮移动到菜单
let unfollowHideTimer = null

const clearUnfollowTimer = () => {
  window.clearTimeout(unfollowHideTimer)
  unfollowHideTimer = null
}

// 鼠标移入按钮或菜单所在容器时，保持菜单打开
const handleFollowMouseEnter = () => {
  clearUnfollowTimer()
  showUnfollow.value = isFollowed.value
}

// 与原项目一致，鼠标移出后延迟100毫秒关闭
const handleFollowMouseLeave = () => {
  clearUnfollowTimer()

  unfollowHideTimer = window.setTimeout(() => {
    showUnfollow.value = false
    unfollowHideTimer = null
  }, 100)
}

// 切换视频、账号或关注状态后，关闭上一轮菜单
watch(
  () => [route.params.id, tokenStore.token, isFollowed.value],
  () => {
    clearUnfollowTimer()
    showUnfollow.value = false
  }
)

// 页面销毁时清理定时器
onBeforeUnmount(clearUnfollowTimer)

// 跳转到当前视频 UP 主的个人主页
const goToUserHome = () => {
  const username = video.value?.username

  // 没有用户名时无法构造主页地址
  if (!username) {
    ElMessage.warning('UP主信息暂不可用')
    return
  }

  router.push({
    name: 'user-home',
    query: { username }
  })
}

// 判断当前视频作者是否就是登录用户
const isOwnVideo = computed(() => {
  return String(userInfo.value.id) === String(video.value?.userId)
})

// 查询当前视频作者的关注状态
const loadFollowStatus = async () => {
  // 离开播放页后，不再发起查询
  if (videoPageDisposed) return

  // 每次调用都更新编号，退出登录时也能使旧查询失效
  const requestId = ++latestFollowRequest
  const requestedToken = tokenStore.token
  const requestedVideoId = String(videoId.value)
  const authorId = video.value?.userId
  const videoRequestId = latestVideoRequest

  // 清除上一个账号或上一个作者的关注状态
  isFollowed.value = false

  // 新的查询开始时，清除上一轮关注操作的忙碌状态
  followLoading.value = false
  // 未登录、作者信息缺失或详情尚未对应当前视频时，不发请求
  if (
    !requestedToken ||
    !authorId ||
    String(video.value?.id) !== requestedVideoId
  ) {
    return
  }

  // 账号、视频、作者及请求轮次都一致时，才接受查询结果
  const isCurrentRequest = () => {
    return !videoPageDisposed &&
      requestId === latestFollowRequest &&
      requestedToken === tokenStore.token &&
      videoRequestId === latestVideoRequest &&
      requestedVideoId === String(videoId.value) &&
      String(authorId) === String(video.value?.userId)
  }

  try {
    // 固定查询发起请求时的作者，避免中途切换视频影响判断
    const response = await getUserFollow(authorId)

    if (!isCurrentRequest()) return

    const result = response.data

    // 校验业务状态和关注列表格式
    if (result?.code !== 200 || !Array.isArray(result.data)) return

    // 使用保存的作者编号判断，不再读取可能已经变化的作者
    isFollowed.value = result.data.some(
      item => String(item.followUserId) === String(authorId)
    )
  } catch {
    // 旧查询失败时，也不能修改当前作者的关注状态
    if (!isCurrentRequest()) return

    isFollowed.value = false
  }
}

// 点击按钮时关注或取消关注视频作者
const toggleFollow = async () => {
  // 离开页面后，不再提交操作
  if (videoPageDisposed) return

  // 未登录时，继续打开已有登录框
  if (!isLoggedIn.value) {
    eventBus.emit('showLogin')
    return
  }

  // 当前操作未完成时，阻止重复提交
  if (followLoading.value) return

  // 保存本次操作对应的账号、视频和作者
  const requestedToken = tokenStore.token
  const requestedVideoId = String(videoId.value)
  const authorId = video.value?.userId
  const videoRequestId = latestVideoRequest

  // 视频详情尚未加载完整时，不发送关注请求
  if (!authorId || String(video.value?.id) !== requestedVideoId) {
    ElMessage.warning('作者信息尚未加载完成，请稍后重试')
    return
  }

  // 与关注查询共用编号，使先前的查询结果失效
  const requestId = ++latestFollowRequest

  // 保存要提交的目标状态，成功后直接采用它
  const targetFollowState = !isFollowed.value

  // 只处理仍属于当前账号、视频和作者的最新结果
  const isCurrentRequest = () => {
    return !videoPageDisposed &&
      requestId === latestFollowRequest &&
      requestedToken === tokenStore.token &&
      videoRequestId === latestVideoRequest &&
      requestedVideoId === String(videoId.value) &&
      String(authorId) === String(video.value?.userId)
  }

  followLoading.value = true

  try {
    // 始终操作提交时的作者，并发送当时确定的目标状态
    const response = await setUserFollow(authorId, targetFollowState)

    if (!isCurrentRequest()) return

    const result = response.data
    if (result?.code !== 200) {
      throw new Error(result?.message || '关注操作失败')
    }

    // 使用保存的目标状态，避免翻转已经发生变化的页面状态
    isFollowed.value = targetFollowState
    ElMessage.success(targetFollowState ? '关注成功' : '已取消关注')
  } catch (error) {
    // 旧操作失败时，不向当前页面显示过时的提示
    if (!isCurrentRequest()) return

    ElMessage.error(
      error.response?.status === 429
        ? '操作过于频繁，请稍后重试'
        : error.response?.data?.message ||
          error.message ||
          '关注操作失败'
    )
  } finally {
    // 旧操作不能结束新操作的加载状态
    if (isCurrentRequest()) {
      followLoading.value = false
    }
  }
}

// 登录或退出登录时，统一更新关注状态
watch(
  () => tokenStore.token,
  () => {
    // 未登录时，函数会清空状态并使之前的查询失效
    loadFollowStatus()
  }
)

// 保存当前播放页的视频 id，传给弹幕列表组件
const videoId = computed(() => route.params.id)
// 首次渲染先显示加载状态，等待视频详情请求完成
const loading = ref(true)
const errorMessage = ref('')
const video = ref(null) // 当前视频详情，初始为空





// 为一种互动创建独立的状态、请求监听和点击处理函数
// action：接口参数；label：提示名称；countField：需要更新的数量字段
const createVideoInteraction = (action, label, countField) => {


  // null 表示尚未获取到真实状态，避免误认为“未点赞”
const isActive = ref(null)

// 查询或提交期间，禁止重复点击
const interactionLoading = ref(false)

// 视频或登录账号变化时，使旧请求失效
let interactionContext = 0

watch(
  () => [videoId.value, video.value?.id, tokenStore.token],
  async ([routeId, id, token], _oldValue, onCleanup) => {
    const context = ++interactionContext

    // 切换视频、切换账号或离开页面时，使本次结果失效
    onCleanup(() => {
      interactionContext += 1
    })

    isActive.value = null
    interactionLoading.value = false

    // 等待新视频详情加载完成，且用户已经登录
    if (!token || !id || String(id) !== String(routeId)) return

    interactionLoading.value = true

    try {
      // 查询当前这种互动的状态
const response = await getVideoInteraction(id, action)
      if (context !== interactionContext) return

      const result = response.data

      // 按照原项目前端的约定，查询结果应为布尔值
      if (result.code !== 200 || typeof result.data !== 'boolean') {
        // 查询返回格式异常时
throw new Error(result.message || `${label}状态返回格式异常`)
      }

      isActive.value = result.data
    } catch (error) {
      if (context !== interactionContext) return

      // 查询失败时保留“状态未知”，不伪造点赞状态
      // 查询失败的 catch 中
    console.error(`获取${label}状态失败：`, error)
    } finally {
      if (context === interactionContext) {
        interactionLoading.value = false
      }
    }
  },
  { immediate: true }
)

// 点击按钮，执行点赞或取消点赞
const toggleInteraction = async () => {
  // 未登录时，通知顶部导航打开已有的登录弹窗
if (!isLoggedIn.value) {
  eventBus.emit('showLogin')
  return
}

  if (interactionLoading.value) return

  // 真实状态未知时，不执行盲目切换
  if (isActive.value === null) {
    // 状态仍为 null 时
ElMessage.warning(`尚未获取到${label}状态，请检查${label}接口`)
    return
  }

  const id = video.value?.id
  if (!id || String(id) !== String(videoId.value)) return

  const context = interactionContext
  const nextActive = !isActive.value
  interactionLoading.value = true

  try {
    // 切换当前这种互动的状态
const response = await toggleVideoInteraction(id, action)
    if (context !== interactionContext) return

    const result = response.data

    if (result.code !== 200) {
      // 提交返回业务失败时
throw new Error(result.message || `${label}操作失败`)
    }

    // 只有服务器确认成功后，才更新状态与数量
    isActive.value = nextActive

 // 配置了数量字段时，才同步更新页面上的计数
if (countField) {
  const count = Number(video.value[countField]) || 0

  video.value[countField] = Math.max(
    0,
    count + (nextActive ? 1 : -1)
  )
}

    // 提交成功时
ElMessage.success(nextActive ? `${label}成功` : `已取消${label}`)
  } catch (error) {
    if (context !== interactionContext) return

    ElMessage.error(
  error.response?.data?.message ||
  error.message ||
  `${label}操作失败，请稍后重试`
)
  } finally {
    if (context === interactionContext) {
      interactionLoading.value = false
    }
  }
}
    // 将状态和点击函数交给外面的按钮使用
  return {
    isActive,
    interactionLoading,
    toggleInteraction
  }
}




// 将通用状态命名为点赞按钮使用的变量
const {
  isActive: isLiked,
  interactionLoading: likeLoading,
  toggleInteraction: toggleLike
} = createVideoInteraction('like', '点赞', 'likesCount')

// 将另一组独立状态用于收藏按钮
const {
  isActive: isFavorited,
  interactionLoading: favoriteLoading,
  toggleInteraction: toggleFavorite
} = createVideoInteraction('favorite', '收藏')

const isCoined = ref(null)
const coinLoading = ref(false)
let coinContext = 0

watch(
  () => [videoId.value, video.value?.id, tokenStore.token],
  async ([routeId, id, token], _oldValue, onCleanup) => {
    const context = ++coinContext
    onCleanup(() => { coinContext += 1 })
    isCoined.value = null

    if (!token || !id || String(id) !== String(routeId)) return

    coinLoading.value = true
    try {
      const response = await getVideoInteraction(id, 'coin')
      if (context !== coinContext) return
      const result = response.data
      if (result.code !== 200 || typeof result.data !== 'boolean') {
        throw new Error(result.message || '投币状态返回格式异常')
      }
      isCoined.value = result.data
    } catch (error) {
      if (context === coinContext) console.error('获取投币状态失败：', error)
    } finally {
      if (context === coinContext) coinLoading.value = false
    }
  },
  { immediate: true }
)

const submitCoin = async () => {
  if (!isLoggedIn.value) {
    eventBus.emit('showLogin')
    return
  }
  if (coinLoading.value || isCoined.value === true) return
  if (isCoined.value === null) {
    ElMessage.warning('投币状态尚未加载完成，请稍后重试')
    return
  }

  const id = video.value?.id
  if (!id || String(id) !== String(videoId.value)) return

  const context = coinContext
  coinLoading.value = true
  try {
    const response = await coinVideo(id)
    if (context !== coinContext) return
    const result = response.data
    if (result.code !== 200 || typeof result.data !== 'boolean') {
      throw new Error(result.message || '投币失败')
    }

    isCoined.value = true
    if (result.data) video.value.coinCount = (Number(video.value.coinCount) || 0) + 1
    ElMessage.success(result.data ? '投币成功' : '你已经给该视频投过币了')
  } catch (error) {
    if (context !== coinContext) return
    ElMessage.error(error.response?.data?.message || error.message || '投币失败，请稍后重试')
  } finally {
    if (context === coinContext) coinLoading.value = false
  }
}


// 与原项目保持一致，默认标题使用网站名称
const pageTitle = useTitle('哔哩哔哩')

// 视频加载完成或切换视频时，同步浏览器标签页标题
watch(
  () => video.value?.title,
  (videoTitle) => {
    pageTitle.value = videoTitle
      ? `${videoTitle} - 哔哩哔哩`
      : '哔哩哔哩'
  },
  { immediate: true }
)



// 保存右侧相关推荐的视频列表
const recommendedVideos = ref([])


// 区分先后发出的推荐请求，只接受最新一次的结果
let latestRecommendedRequest = 0

// 加载相关推荐，并排除当前正在播放的视频
const loadRecommendedVideos = async () => {
  // 离开播放页后，不再发起新的请求
  if (videoPageDisposed) return

  // 保存请求编号、当前视频 id，以及对应的视频加载轮次
  const requestId = ++latestRecommendedRequest
  const requestedVideoId = String(videoId.value)
  const videoRequestId = latestVideoRequest

  // 只允许当前视频的最新请求更新推荐列表
  const isCurrentRequest = () => {
    return !videoPageDisposed &&
      requestId === latestRecommendedRequest &&
      videoRequestId === latestVideoRequest &&
      requestedVideoId === String(videoId.value)
  }

  try {
    // 继续使用现有的视频列表接口
    const response = await getVideoList()

    // 切换视频后，旧请求的结果不再参与页面更新
    if (!isCurrentRequest()) return

    const result = response.data

    // 业务失败或列表格式不正确时，展示已有的空状态
    if (result?.code !== 200 || !Array.isArray(result.data)) {
      recommendedVideos.value = []
      return
    }

    // 保留现有规则：排除当前视频，最多展示 4 条
    recommendedVideos.value = result.data
      .filter(item => String(item.id) !== requestedVideoId)
      .slice(0, 4)
  } catch {
    // 旧请求失败时，不能清空当前已经加载好的推荐列表
    if (!isCurrentRequest()) return

    recommendedVideos.value = []
  }
}
// 区分先后发出的详情请求
let latestVideoRequest = 0

// 离开页面后，不再接受尚未返回的详情结果
let videoPageDisposed = false

onBeforeUnmount(() => {
  videoPageDisposed = true
  latestVideoRequest += 1
})

// 根据当前视频编号请求详情
const loadVideo = async () => {
  const requestId = ++latestVideoRequest
  const requestedId = String(videoId.value)

  // 确认页面仍存在，而且当前视频仍对应这次请求
  const isCurrentRequest = () => {
    return !videoPageDisposed &&
      requestId === latestVideoRequest &&
      requestedId === String(videoId.value)
  }

  loading.value = true
  errorMessage.value = ''

  // 加载新视频时，清除上一条视频的详情
  video.value = null

  try {
    const response = await getVideoDetail(requestedId)

    // 旧请求返回时，停止处理
    if (!isCurrentRequest()) return false

    const result = response.data

    // HTTP成功后，还要检查业务状态
    if (result?.code !== 200) {
      throw new Error(result?.message || '视频详情加载失败')
    }

    const data = result.data

    // 只有拿到对应视频的对象数据，才允许进入展示状态
    if (
      !data ||
      typeof data !== 'object' ||
      Array.isArray(data) ||
      String(data.id) !== requestedId
    ) {
      throw new Error('未获取到对应的视频信息')
    }

    video.value = data

    // 保留现有的作者关注状态查询
    await loadFollowStatus()

    // 告诉调用方，这次加载是否仍然有效
    return isCurrentRequest()
  } catch (error) {
    if (!isCurrentRequest()) return false

    video.value = null
 // 后端限流时，显示明确的操作提示
if (error.response?.status === 429) {
  errorMessage.value = '访问过于频繁，请稍等几秒后刷新重试'
} else {
  // 其他错误继续保留原来的处理方式
  errorMessage.value =
    error.response?.data?.message ||
    error.message ||
    '视频详情加载失败，请稍后重试'
}

    return false
  } finally {
    // 旧请求不能提前结束新请求的加载状态
    if (isCurrentRequest()) {
      loading.value = false
    }
  }
}

// 保存当前视频的评论列表
const comments = ref([])
// 将后端返回的平铺数据整理成“一级评论 + 回复列表”
const commentThreads = computed(() => {
  // parentId 为空或 0，表示一级评论
  // 创建新对象，避免直接修改后端返回的原始数据
  const threads = comments.value
    .filter(item => item.parentId == null || String(item.parentId) === '0')
    .map(item => ({ ...item, replies: [] }))

  // 用评论 ID 建立索引，方便查找每条回复所属的原评论
  const threadMap = new Map(
    threads.map(item => [String(item.id), item])
  )

  // 将回复放入对应原评论的 replies 数组
  for (const item of comments.value) {
    const parent = threadMap.get(String(item.parentId))
    if (parent) parent.replies.push(item)
  }

  return threads
})
// 保存评论输入框中的内容
const commentContent = ref('')
// 保存当前展开回复输入框的评论 ID 和输入内容
const replyingCommentId = ref(null)
const replyContent = ref('')

// 一次只允许提交一个回复
const replySubmitting = ref(false)

// 展开或收起回复输入框
const toggleReply = (commentId) => {
  // 提交期间不切换输入框，避免混淆回复目标
  if (replySubmitting.value) return

  if (!isLoggedIn.value) {
    eventBus.emit('showLogin')
    return
  }

  // 再次点击同一条评论时，收起并清空输入框
  if (replyingCommentId.value === commentId) {
    replyingCommentId.value = null
    replyContent.value = ''
    return
  }

  replyingCommentId.value = commentId
  replyContent.value = ''
}

// 将回复保存到后端，再重新查询评论列表
const submitReply = async () => {
  if (videoPageDisposed || replySubmitting.value) return

  if (!isLoggedIn.value) {
    eventBus.emit('showLogin')
    return
  }

  const draft = replyContent.value
  const content = draft.trim()
  const submittedParentId = replyingCommentId.value

  if (!submittedParentId) return

  if (!content) {
    ElMessage.warning('请输入回复内容')
    return
  }

  // 与后端 TINYTEXT 的 255 字节限制保持一致
  // 中文和表情可能占多个字节，不能只检查字符个数
  if (new TextEncoder().encode(content).length > 255) {
    ElMessage.warning('回复内容过长，请缩短后再发布')
    return
  }

  // 固定本次提交所属的视频、账号和视频加载批次
  const submittedVideoId = String(videoId.value)
  const submittedToken = tokenStore.token
  const videoRequestId = latestVideoRequest

  const isCurrentContext = () => {
    return !videoPageDisposed &&
      submittedVideoId === String(videoId.value) &&
      submittedToken === tokenStore.token &&
      videoRequestId === latestVideoRequest
  }

  replySubmitting.value = true

  try {
    const response = await addReply(
      submittedVideoId,
      submittedParentId,
      content
    )

    // 切换视频或账号后，忽略旧请求对页面的更新
    if (!isCurrentContext()) return

    const result = response.data

    if (result?.code !== 200) {
      throw new Error(result?.message || '回复发布失败')
    }

    // 只清除本次提交对应的输入框和草稿
    if (replyingCommentId.value === submittedParentId &&
        replyContent.value === draft) {
      replyContent.value = ''
      replyingCommentId.value = null
    }

    ElMessage.success('回复发布成功')

    // 从后端重新查询，展示真正保存成功的回复
    await loadComments()
  } catch (error) {
    if (!isCurrentContext()) return

    // 失败时保留草稿；HTTP 401 由统一请求拦截器处理
    ElMessage.error(
      error.response?.data?.message ||
      error.message ||
      '回复发布失败，请稍后重试'
    )
  } finally {
    // 上面禁止了并行提交，因此这里统一结束等待状态
    replySubmitting.value = false
  }
}
// 保存评论请求的加载状态
const commentsLoading = ref(false)
// 区分先后发出的评论请求，只接受最新一次的结果
let latestCommentsRequest = 0
// 单独记录发布评论的状态，防止连续点击重复提交
const commentSubmitting = ref(false)


// 控制表情选择面板是否显示
const showEmojiPicker = ref(false)

// 保存表情面板的位置
const emojiPosition = ref({
  top: '40px',
  left: '0'
})

// 切换表情面板
const toggleEmojiPicker = (event) => {
  // 阻止点击事件继续冒泡
  event.stopPropagation()

  // 切换面板显示状态
  showEmojiPicker.value = !showEmojiPicker.value
}

// 将选中的表情添加到评论内容中
const insertEmoji = (emoji) => {
  // 将表情追加到输入框末尾
  commentContent.value += emoji

  // 选择后关闭表情面板
  showEmojiPicker.value = false
}

// 点击页面其他区域时关闭表情面板
const closeEmojiPicker = (event) => {
  // 查找当前点击位置是否在表情按钮内部
  const emojiButton = event.target.closest('.emoji-picker')

  // 点击外部区域时关闭面板
  if (!emojiButton) {
    showEmojiPicker.value = false
  }
}

// 组件挂载后监听页面点击事件
onMounted(() => {
  document.addEventListener('click', closeEmojiPicker)
})
// 从相关推荐切换视频时，重新加载当前播放页的数据
watch(videoId, async (newVideoId, oldVideoId) => {
  // 忽略空 id 或没有实际变化的情况
  if (!newVideoId || newVideoId === oldVideoId) {
    return
  }

      // 切换视频后，上一轮评论请求立即失效
    latestCommentsRequest += 1

    // 重置旧视频的评论加载状态，等待新视频重新请求
    commentsLoading.value = false
  // 清除上一条视频的页面状态
  comments.value = []
  recommendedVideos.value = []
  commentContent.value = ''
  replyingCommentId.value = null
  replyContent.value = ''
 // 清除上一个账号或上一个作者的关注状态
isFollowed.value = false
// 新的查询开始时，清除上一轮关注操作的忙碌状态
followLoading.value = false

showEmojiPicker.value = false

  // 加载新视频详情后，再加载其评论和相关推荐
  // 详情加载失败或已切换视频时，停止这一轮后续加载
const loaded = await loadVideo()
if (!loaded) return
  await Promise.all([
    loadComments(),
    loadRecommendedVideos()
  ])
})


// 离开播放页时，清理监听并恢复网站默认标题
onBeforeUnmount(() => {
  document.removeEventListener('click', closeEmojiPicker)

  // 避免首页、私信等页面继续显示上一个视频的名称
  pageTitle.value = '哔哩哔哩'
})
// 请求当前视频的评论列表
const loadComments = async () => {
  // 页面已经卸载时，不再发起评论请求
  if (videoPageDisposed) return

  // 记录本次评论请求，以及它所属的那一轮视频详情请求
  const requestId = ++latestCommentsRequest
  const requestedVideoId = String(videoId.value)
  const videoRequestId = latestVideoRequest

  // 只有当前页面、当前视频和最新请求，才允许更新评论区
  const isCurrentRequest = () => {
    return !videoPageDisposed &&
      requestId === latestCommentsRequest &&
      videoRequestId === latestVideoRequest &&
      requestedVideoId === String(videoId.value)
  }

  commentsLoading.value = true

  try {
    // 使用发起请求时保存的视频 id
    const response = await getComments(requestedVideoId)

    // 旧请求返回后，直接忽略它的结果
    if (!isCurrentRequest()) return

    const result = response.data

    // 检查业务状态，避免把接口报错当作正常评论
    if (result?.code !== 200) {
      throw new Error(result?.message || '评论加载失败')
    }

    // 正常评论数据应当是数组，没有评论时返回空数组
    if (!Array.isArray(result.data)) {
      throw new Error('评论列表数据格式不正确')
    }

    comments.value = result.data
  } catch (error) {
    // 旧请求失败时，不清空当前评论，也不显示过时的提示
    if (!isCurrentRequest()) return

    comments.value = []

    ElMessage.error(
      error.response?.data?.message ||
      error.message ||
      '评论加载失败，请稍后重试'
    )
  } finally {
    // 只有最新请求才能结束当前评论区的加载状态
    if (isCurrentRequest()) {
      commentsLoading.value = false
    }
  }
}

// 发布一条评论
const submitComment = async () => {
  // 请求未结束时，阻止重复提交
  if (commentSubmitting.value) return

  // 未登录时打开已有登录框，保留输入内容
  if (!isLoggedIn.value) {
    eventBus.emit('showLogin')
    return
  }

  // 保存原始草稿，发送时去掉首尾空白
  const draft = commentContent.value
  const content = draft.trim()

  if (!content) {
    ElMessage.warning('评论内容不能为空')
    return
  }

  // 保存本次提交对应的视频和账号
  const submittedVideoId = videoId.value
  const submittedToken = tokenStore.token

  // 判断返回结果是否仍属于当前页面和当前账号
  const isCurrentContext = () => {
    return videoId.value === submittedVideoId &&
      tokenStore.token === submittedToken
  }

  commentSubmitting.value = true

  try {
    const response = await addComment(submittedVideoId, content)
    if (!isCurrentContext()) return

    const result = response.data

    // HTTP请求成功不等于评论发布成功，还需要检查业务状态码
    if (result.code !== 200) {
      throw new Error(result.message || '评论发布失败')
    }

    // 用户等待期间可能继续输入，只清除本次提交的原始草稿
    if (commentContent.value === draft) {
      commentContent.value = ''
    }

    ElMessage.success('评论发布成功')

    // 发布成功后重新读取真实评论列表
    await loadComments()
  } catch (error) {
    if (!isCurrentContext()) return

    // HTTP 401 表示当前登录凭证未被服务器接受
    if (error.response?.status === 401) {
      ElMessage.warning('登录状态已失效，请重新登录')
      eventBus.emit('showLogin')
      return
    }

    // 其他错误显示具体原因，不再全部归为未登录
    // 失败时不清空草稿，方便用户稍后重试
    ElMessage.error(
      error.response?.data?.message ||
      error.message ||
      '评论发布失败，请稍后重试'
    )
  } finally {
    commentSubmitting.value = false
  }
}

// 首次进入播放页时，加载详情、评论和相关推荐
onMounted(async () => {
  // 详情加载失败或已切换视频时，不再启动这一轮后续请求
  const loaded = await loadVideo()
  if (!loaded) return

  // 评论和推荐相互独立，同时发起，避免推荐请求拖慢评论显示
  await Promise.all([
    loadComments(),
    loadRecommendedVideos()
  ])
})


// 点击私信按钮时，检查登录状态并进入聊天页面
const goToChat = async () => {
  // 与点赞、收藏和关注保持相同的登录入口
  if (!isLoggedIn.value) {
    eventBus.emit('showLogin')
    return
  }

  const username = video.value?.username

  if (!username) {
    ElMessage.warning('视频详情没有返回作者账号，暂时无法打开私信')
    return
  }

  try {
    // 等待路由完成，捕获聊天页面加载失败等错误
    const failure = await router.push({
      name: 'chat',
      query: { username }
    })

    if (failure) {
      ElMessage.warning('页面跳转未完成，请刷新后重试')
    }
  } catch (error) {
    // 控制台保留详细原因，页面展示简短提示
    console.error('打开私信页面失败：', error)
    ElMessage.error('聊天页面加载失败，请查看控制台错误')
  }
}

</script>

<style scoped>


/* 播放页的整体宽度 */
.detail-page {
  width: 100%;
  max-width: 1200px;
  box-sizing: border-box;
  margin: 0 auto;
  padding: 24px 32px;
}

/* 播放器和下方信息组成一个完整区域 */
.player-section {
  overflow: visible;
  border-radius: 8px;
  background: #fff; 
}

/* 保持播放器为 16:9 比例 */
.video-player {
  display: block;
  width: 100%;
  aspect-ratio: 16 / 9;
  border-radius: 8px 8px 0 0;
  background: #000;
}

/* 播放器下方的视频信息区域 */
.video-meta {
  padding: 20px 24px;
  background: #fff;
}

/* 视频标题样式 */
.video-title {
  margin: 0 0 12px;
  color: #18191c;
  font-size: 24px;
  font-weight: 600;
}

/* 视频简介整体区域 */
.video-description {
  margin-top: 16px;
  padding: 16px;
  border-radius: 8px;
  background: #f6f7f8;
}

/* 视频简介标题 */
.description-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  color: #18191c;
  font-weight: 500;
}

/* 视频简介正文 */
.description-content {
  color: #61666d;
  font-size: 14px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}


/* 播放器和右侧信息卡片的两列布局 */
.detail-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: 20px;
  align-items: start;
}

/* 播放器全屏时，右侧区域移到播放器下方 */
.detail-layout.is-collapsed {
  grid-template-columns: minmax(0, 1fr);
}

/* 右侧 UP 主信息卡片 */
.uploader-card {
  padding: 20px;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
}

/* 横向排列头像和昵称 */
.uploader-header {
  display: flex;
  align-items: center;
  gap: 12px;
}

/* UP 主昵称和身份文字 */
.uploader-text {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.uploader-text strong {
  color: #18191c;
  font-size: 16px;
}

.uploader-text span {
  color: #9499a0;
  font-size: 13px;
}

/* UP 主简介 */
.uploader-description {
  margin: 18px 0;
  color: #61666d;
  font-size: 14px;
  line-height: 1.6;
}

/* 关注按钮 */
.follow-button {
  width: 100%;
  padding: 9px 0;
  border: 0;
  border-radius: 4px;
  color: #fff;
  background: #fb7299;
  cursor: pointer;
}

/* 窄屏时将右侧卡片放到播放器下方 */
@media (max-width: 900px) {
  .detail-layout {
    grid-template-columns: 1fr;
  }
}

/* 相关推荐区域与 UP 主卡片保持间距 */
.recommendations {
  margin-top: 20px;
  padding: 20px;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
}

/* 相关推荐标题 */
.recommendations-title {
  margin: 0 0 16px;
  color: #18191c;
  font-size: 18px;
}

/* 单条推荐视频 */
.recommend-item {
  display: flex;
  gap: 10px;
  margin-bottom: 14px;
  color: inherit;
  text-decoration: none;
}

/* 推荐视频封面 */
.recommend-cover {
  width: 108px;
  height: 60px;
  flex-shrink: 0;
  border-radius: 4px;
  object-fit: cover;
  background: #f1f2f3;
}

/* 推荐视频文字区域 */
.recommend-info {
  min-width: 0;
}

/* 推荐视频标题最多显示两行 */
.recommend-info h3 {
  display: -webkit-box;
  margin: 0 0 6px;
  overflow: hidden;
  color: #18191c;
  font-size: 14px;
  font-weight: 500;
  line-height: 1.4;
  text-overflow: ellipsis;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

/* 推荐视频 UP 主昵称 */
.recommend-info p {
  margin: 0;
  overflow: hidden;
  color: #9499a0;
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 没有推荐内容时的提示 */
.empty-recommendations {
  margin: 0;
  color: #9499a0;
  font-size: 14px;
}
/* 右侧区域按照原项目纵向排列 */
.recommend-section {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-height: calc(100vh - 120px);
  overflow-y: auto;
}

/* 弹幕组件自身已有顶部间距，这里交给父容器统一控制 */
.recommend-section :deep(.danmaku-list-container) {
  margin-top: 0;
}

/* 相关推荐由父容器统一控制间距 */
.recommend-section .recommendations {
  margin-top: 0;
}

/* 窄屏时右侧内容放到播放器下方 */
@media (max-width: 900px) {
  .recommend-section {
    max-height: none;
    overflow: visible;
  }
}
/* 视频播放量和发布时间 */
.video-stats {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
  color: #9499a0;
  font-size: 14px;
}

/* 分隔符 */
.bullet {
  color: #c9ccd0;
}

/* 横向排列视频互动按钮 */
.video-actions {
  display: flex;
  gap: 16px;
  padding: 16px 0;
  border-bottom: 1px solid #f1f2f3;
}

/* 互动按钮的基础样式 */
.action-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 16px;
  border: 0;
  border-radius: 6px;
  color: #61666d;
  background: transparent;
  cursor: pointer;
  font-size: 14px;
  transition: color 0.2s, background 0.2s;
}

/* 互动图标尺寸 */
.action-icon {
  width: 24px;
  height: 24px;
}

/* 鼠标悬停时使用原项目的蓝色 */
.action-btn:hover {
  color: #00a1d6;
  background: #f1f2f3;
}

/* 评论区整体样式 */
.comment-section {
  margin-top: 20px;
  padding: 24px;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.05);
}

/* 评论区标题 */
.comment-header {
  margin-bottom: 24px;
}

.comment-header h2 {
  margin: 0;
  color: #18191c;
  font-size: 20px;
  font-weight: 600;
}

/* 评论输入区域 */
.comment-input-area {
  display: flex;
  gap: 16px;
  margin-bottom: 24px;
  padding-bottom: 24px;
  border-bottom: 1px solid #f1f2f3;
}

/* 输入框右侧区域 */
.input-wrapper {
  flex: 1;
  min-width: 0;
}

/* 评论发布按钮区域 */
.comment-tools {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

/* 评论列表 */
.comment-list {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* 单条评论 */
.comment-item {
  display: flex;
  gap: 16px;
  padding: 12px 0;
  border-bottom: 1px solid #f1f2f3;
}

/* 评论内容区域 */
.comment-content {
  flex: 1;
  min-width: 0;
}

/* 评论用户昵称 */
.comment-user {
  margin-bottom: 6px;
  color: #fb7299;
  font-size: 14px;
  font-weight: 500;
}

/* 评论正文 */
.comment-text {
  margin-bottom: 8px;
  color: #18191c;
  font-size: 14px;
  line-height: 1.6;
  word-break: break-word;
}

/* 评论底部信息 */
.comment-info {
  display: flex;
  justify-content: space-between;
  color: #9499a0;
  font-size: 12px;
}

/* 评论操作区域 */
.comment-actions {
  display: flex;
  gap: 16px;
}

/* 空评论提示 */
.comment-empty {
  margin: 24px 0;
  color: #9499a0;
  font-size: 14px;
  text-align: center;
}

/* 小屏幕适配 */
@media (max-width: 600px) {
  .comment-section {
    padding: 16px;
  }

  .comment-input-area {
    gap: 10px;
  }

  .comment-item {
    gap: 10px;
  }

  .comment-info {
    align-items: flex-start;
    flex-direction: column;
    gap: 6px;
  }
}

/* 评论工具栏左右分布 */
.comment-tools {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12px;
}

/* 表情按钮 */
.emoji-picker {
  position: relative;
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 6px 12px;
  border-radius: 4px;
  color: #61666d;
  cursor: pointer;
  font-size: 14px;
}

/* 表情按钮悬停效果 */
.emoji-picker:hover {
  color: #fb7299;
  background: #f4f5f7;
}

/* 评论操作按钮和点赞数 */
.comment-action {
  padding: 0;
  border: 0;
  color: #9499a0;
  background: transparent;
  cursor: pointer;
  font-size: 12px;
}

/* 鼠标悬停时突出显示评论操作 */
.comment-action:hover {
  color: #fb7299;
}

/* 回复输入区域 */
.reply-form {
  margin-top: 14px;
  padding: 12px;
  border-radius: 6px;
  background: #f6f7f8;
}

/* 回复区域下方的说明和收起按钮 */
.reply-tools {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 8px;
  color: #9499a0;
  font-size: 12px;
}

/* 收起和发布回复按钮 */
.reply-buttons {
  display: flex;
  gap: 8px;
}
/* 已关注状态使用浅色按钮，便于识别切换状态 */
.follow-button.is-followed {
  border: 1px solid #dcdfe6;
  color: #61666d;
  background: #fff;
}

/* 提示头像和昵称可以点击进入 UP 主主页 */
.uploader-header .el-avatar,
.uploader-text strong {
  cursor: pointer;
}

/* 私信入口采用原项目的浅色按钮风格 */
/* 私信按钮与关注按钮保持相同宽度，使用浅粉色提高辨识度 */
.uploader-card .message-button,
.message-button {
  display: flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: 100%;
  min-height: 40px;
  margin-top: 10px;
  padding: 9px 16px;
  border: 1px solid #fb7299;
  border-radius: 6px;
  background: #fff1f5;
  color: #fb7299;
  font: inherit;
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
}

.message-button:hover {
  background: #fb7299;
  color: #fff;
}


/* 与原项目一致，点赞成功后文字和图标变蓝 */
.action-btn.is-active {
  color: #00a1d6;
}

.action-btn.is-active .action-icon {
  filter: invert(47%) sepia(87%) saturate(1654%)
    hue-rotate(165deg) brightness(99%) contrast(96%);
}

/* 请求期间提示按钮正在处理 */
.action-btn:disabled {
  cursor: wait;
  opacity: 0.6;
}


/* 下拉菜单相对于关注按钮定位 */
.follow-btn-wrapper {
  position: relative;
  width: 100%;
}

/* 对齐原项目的蓝色关注按钮和图标布局 */
.follow-btn-wrapper .follow-button {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  box-sizing: border-box;
  height: 36px;
  padding: 0 12px;
  border: 1px solid #00aeec;
  border-radius: 8px;
  background: #00aeec;
}

.follow-btn-wrapper .follow-button.is-followed {
  border-color: #e3e5e7;
  background: #fff;
  color: #61666d;
}

.follow-icon {
  width: 20px;
  height: 20px;
}

.follow-button:not(.is-followed) .follow-icon {
  filter: brightness(0) invert(1);
}

.follow-button.is-followed .follow-icon {
  filter: brightness(0.6);
}

/* 与原项目相同的取消关注下拉菜单 */
.unfollow-dropdown {
  position: absolute;
  top: calc(100% + 3px);
  left: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  box-sizing: border-box;
  width: 100%;
  padding: 8px;
  border: 1px solid #e3e5e7;
  border-radius: 8px;
  background: #fff;
  color: #61666d;
  font: inherit;
  font-size: 14px;
  box-shadow: 0 2px 8px rgb(0 0 0 / 10%);
  cursor: pointer;
}

.unfollow-dropdown:hover {
  background: #f4f5f7;
  color: #18191c;
}

.follow-btn-wrapper button:disabled {
  cursor: wait;
  opacity: 0.6;
}

/* 回复列表位于原评论下方，使用浅色背景区分 */
.reply-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin-top: 14px;
  padding: 12px;
  border-radius: 6px;
  background: #f6f7f8;
}

/* 单条回复：左侧头像，右侧正文 */
.reply-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

/* 避免长回复挤压头像 */
.reply-item > .el-avatar {
  flex-shrink: 0;
}

/* 允许长文本在剩余空间内换行 */
.reply-body {
  flex: 1;
  min-width: 0;
}
</style>
