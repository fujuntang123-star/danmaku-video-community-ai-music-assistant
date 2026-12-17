
<template>
  <el-popover
    v-model:visible="visible"
    trigger="hover"
    placement="bottom"
    :width="300"
    :show-arrow="false"
    :offset="-10"
    :show-after="100"
    :hide-after="200"
    popper-class="header-user-popover"
  >
    <!-- reference 插槽放触发面板的小头像 -->
    <template #reference>
      <button
        class="user-avatar-trigger"
        :class="{ faded: visible }"
        type="button"
        aria-label="打开用户菜单"
        @click="visible = true"
      >
        <el-avatar
          :size="42"
          :src="userInfo.userPic || defaultAvatar"
        />
      </button>
    </template>

    <!-- 默认插槽放展开后的面板内容 -->
    <div class="user-panel">
      <!-- 原项目面板顶部放大的头像，点击进入公开主页 -->
      <button
        class="avatar-showcase"
        type="button"
        aria-label="查看我的主页"
        @click="goToUserHome"
      >
        <el-avatar
          :size="80"
          :src="userInfo.userPic || defaultAvatar"
        />
      </button>

      <div class="user-header">
        <div class="user-basic">
          <h3 class="username">
            {{ userInfo.nickname || userInfo.username }}
          </h3>

          <!-- 原项目的硬币数量暂时是固定值 -->
          <div class="user-level">硬币 0</div>
        </div>

        <div class="user-stats">
          <div class="stat-item">
            <span class="num">{{ userInfo.followCount ?? 0 }}</span>
            <span class="label">关注</span>
          </div>

          <div class="stat-item">
            <span class="num">{{ userInfo.fansCount ?? 0 }}</span>
            <span class="label">粉丝</span>
          </div>

          <div class="stat-item">
            <span class="num">1</span>
            <span class="label">动态</span>
          </div>
        </div>
      </div>

      <!-- 保留原项目的会员推广展示，没有购买操作 -->
      <div class="vip-section">
        <span class="vip-tag">大会员限时5.1折</span>
        <span class="vip-text">年卡98.5元/月</span>
      </div>

      <!-- 菜单布局和顺序与原项目对应 -->
      <div class="menu-list">
        <button
          class="menu-item"
          type="button"
          @click="goToUserCenter('videos')"
        >
          <el-icon><User /></el-icon>
          个人中心
        </button>

        <button
          class="menu-item"
          type="button"
          @click="goToUserCenter('edit-profile')"
        >
          <el-icon><Edit /></el-icon>
          编辑资料
        </button>

        <!-- 原项目这两个菜单项目前只有展示，没有点击逻辑 -->
        <div class="menu-item">
          <el-icon><VideoCamera /></el-icon>
          投稿管理
        </div>

        <div class="menu-item">
          <el-icon><Star /></el-icon>
          推荐服务
        </div>
      </div>

      <button
        class="logout-button"
        type="button"
        :disabled="isLoggingOut"
        @click="handleLogout"
      >
        {{ isLoggingOut ? '正在退出……' : '退出登录' }}
      </button>
    </div>
  </el-popover>
</template>






<script setup>
import { computed, nextTick, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  User,
  Edit,
  VideoCamera,
  Star
} from '@element-plus/icons-vue'

import { useUserInfoStore } from '../../stores/userInfo.js'
import { useTokenStore } from '../../stores/token.js'
import { logout } from '../../api/user.js'
import eventBus from '../../utils/eventBus.js'

const router = useRouter()
const userInfoStore = useUserInfoStore()
const tokenStore = useTokenStore()

// 控制面板显示，以及退出登录按钮的请求状态
const visible = ref(false)
const isLoggingOut = ref(false)

// Header 已经获取了用户资料，这里直接读取共享状态
const userInfo = computed(() => userInfoStore.info || {})

const defaultAvatar =
  'https://cube.elemecdn.com/3/7c/3ea6beec64369c2642b92c6726f1epng.png'

// 点击面板中的大头像，查看自己的公开主页
const goToUserHome = () => {
  const username = userInfo.value.username

  if (!username) {
    ElMessage.warning('用户资料尚未加载，请稍后重试')
    return
  }

  visible.value = false

  router.push({
    name: 'user-home',
    query: { username }
  })
}

// 进入个人中心，并通知它选择指定模块
const goToUserCenter = async (navName = 'videos') => {
  visible.value = false

  await router.push({ name: 'user-center' })

  // 等待个人中心挂载并注册事件，然后发送切换通知
  await nextTick()
  eventBus.emit('selectUserCenterNav', navName)
}

// 后端退出成功后，再清理前端的登录状态
const handleLogout = async () => {
  if (isLoggingOut.value) return

  isLoggingOut.value = true

  try {
    const response = await logout()
    const result = response.data

    if (result.code !== 200) {
      ElMessage.error(result.message || '退出登录失败')
      return
    }

    visible.value = false
    userInfoStore.removeInfo()
    tokenStore.removeToken()

    await router.push('/')
    ElMessage.success('已退出登录')
  } catch (error) {
    ElMessage.error(
      error.response?.data?.message || '退出登录失败，请稍后重试'
    )
  } finally {
    isLoggingOut.value = false
  }
}
</script>


<style scoped>
/* 弹层会挂载到 body，用唯一的全局类调整外层样式 */
:global(.el-popover.el-popper.header-user-popover) {
  padding: 0;
  overflow: visible;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 12px rgb(0 0 0 / 10%);
}

/* 导航栏中的小头像 */
.user-avatar-trigger {
  display: flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: 50px;
  height: 50px;
  padding: 4px;
  border: 0;
  border-radius: 50%;
  background: transparent;
  cursor: pointer;
  transition: opacity 0.2s;
}

.user-avatar-trigger :deep(.el-avatar) {
  border: 2px solid #fff;
}

/* 面板展开后由大头像承接视觉位置，保留触发区域避免闪烁 */
.user-avatar-trigger.faded {
  opacity: 0;
}

/* 顶部留出空间，放置突出的圆形大头像 */
.user-panel {
  position: relative;
  padding-top: 42px;
}

.avatar-showcase {
  position: absolute;
  top: -42px;
  left: 50%;
  display: flex;
  padding: 4px;
  border: 0;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 2px 8px rgb(0 0 0 / 10%);
  transform: translateX(-50%);
  cursor: pointer;
  animation: avatar-appear 0.25s ease-out;
}

.avatar-showcase :deep(.el-avatar) {
  border: 4px solid #fff;
}

.user-header {
  padding: 16px;
  text-align: center;
}

.user-basic {
  margin-bottom: 16px;
}

.username {
  margin: 0 0 8px;
  overflow-wrap: anywhere;
  color: #18191c;
  font-size: 18px;
  font-weight: bold;
}

.user-level {
  color: #61666d;
  font-size: 14px;
}

/* 关注、粉丝和动态横向均匀排列 */
.user-stats {
  display: flex;
  justify-content: space-around;
  padding: 12px 0;
  border-top: 1px solid #f0f0f0;
  border-bottom: 1px solid #f0f0f0;
}

.stat-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.num {
  color: #18191c;
  font-size: 16px;
  font-weight: bold;
}

.label {
  color: #61666d;
  font-size: 12px;
}

/* 原项目的会员推广区域 */
.vip-section {
  padding: 12px 16px;
  border-bottom: 1px solid #f0f0f0;
  background: #fcfcfc;
}

.vip-tag {
  margin-right: 8px;
  padding: 2px 6px;
  border-radius: 4px;
  background: #fb7299;
  color: #fff;
  font-size: 12px;
}

.vip-text {
  color: #61666d;
  font-size: 14px;
}

/* 菜单按钮去掉浏览器默认外观 */
.menu-list {
  padding: 8px 16px;
}

.menu-item {
  display: flex;
  align-items: center;
  gap: 8px;
  box-sizing: border-box;
  width: 100%;
  padding: 12px 0;
  border: 0;
  background: transparent;
  color: #18191c;
  font: inherit;
  font-size: 14px;
  text-align: left;
}

button.menu-item {
  cursor: pointer;
}

.menu-item:hover {
  color: #fb7299;
}

.menu-item .el-icon {
  font-size: 18px;
}

.logout-button {
  width: 100%;
  padding: 12px 0;
  border: 0;
  border-top: 1px solid #f0f0f0;
  background: transparent;
  color: #61666d;
  font-size: 14px;
  cursor: pointer;
}

.logout-button:hover {
  color: #fb7299;
}

.logout-button:disabled {
  cursor: wait;
  opacity: 0.6;
}

/* 大头像展开动画 */
@keyframes avatar-appear {
  from {
    opacity: 0;
    transform: translateX(-50%) scale(0.85);
  }

  to {
    opacity: 1;
    transform: translateX(-50%) scale(1);
  }
}
</style>