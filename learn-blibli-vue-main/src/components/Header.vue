<template>
    <!-- 根据页面与滚动状态切换透明导航 -->
  <header
    class="site-header"
    :class="{ 'is-transparent': isTransparent }"
  >
    <!-- 左侧：网站名称和主导航 -->
       <div class="left-section">
      <!-- 原项目的电视图标和网站名称，点击返回首页 -->
      <router-link class="logo" to="/" aria-label="返回首页">
        <span class="tv-icon">
          <el-icon><Monitor /></el-icon>
        </span>
        <span class="logo-text">哔哩哔哩</span>
      </router-link>

      <nav class="nav-links" aria-label="网站主导航">
        <!-- 首页使用精确匹配，只有地址为 / 时才高亮 -->
        <router-link
          to="/"
          class="nav-item"
          exact-active-class="active"
        >
          首页
        </router-link>

        <!-- Vue Router 根据当前路由自动添加 active 类 -->
        <router-link
          to="/anime"
          class="nav-item"
          active-class="active"
        >
          番剧
        </router-link>

        <!-- 原项目没有实现直播页面，继续保留展示入口 -->
<span class="nav-item">直播</span>

<!-- 音乐入口：进入 AI 音乐助手页面 -->
<router-link
  to="/music"
  class="nav-item"
  active-class="active"
>
  音乐
</router-link>
      </nav>
    </div>
    <!-- 中间：搜索框 -->
    <!-- 提交搜索关键词并跳转到结果页 -->
<form class="search-form" @submit.prevent="handleSearch">
  <input
    v-model="searchKeyword"
    class="search-box"
    type="search"
    placeholder="输入关键词搜索"
    aria-label="输入搜索关键词"
    @focus="openSearchHistory"
    @blur="showSearchHistory = false"
  >
  <button class="search-submit" type="submit" aria-label="搜索">
    <el-icon><Search /></el-icon>
  </button>

<!-- 按下鼠标时保留输入焦点，确保历史词可以正常点击 -->
<div
  v-if="showSearchHistory && filteredSearchHistory.length"
  class="search-history-dropdown"
  @mousedown.prevent
>
  <!-- 未输入关键词时，显示历史标题和清空入口 -->
  <template v-if="!searchKeyword.trim()">
    <div class="search-history-header">
      <span>搜索历史</span>
      <button type="button" @click.stop="handleClearSearchHistory">
        清空
      </button>
    </div>

    <!-- 原项目使用可以自动换行的历史标签 -->
    <div class="history-tags">
      <button
        v-for="item in displaySearchHistory"
        :key="item"
        class="history-tag"
        type="button"
        @click.stop="selectSearchHistory(item)"
      >
        <el-icon><Clock /></el-icon>
        <span class="search-history-text">{{ item }}</span>
      </button>
    </div>
  </template>

  <!-- 输入关键词后，显示匹配建议及高亮文字 -->
  <div v-else>
    <button
      v-for="item in filteredSearchHistory"
      :key="item"
      class="search-history-item"
      type="button"
      @click.stop="selectSearchHistory(item)"
    >
      <el-icon><Search /></el-icon>

      <span class="search-history-text">
        <span
          v-for="(part, index) in splitHistoryText(item)"
          :key="index"
          :class="{ 'keyword-highlight': part.matched }"
        >{{ part.text }}</span>
      </span>
    </button>
  </div>
</div>
</form> 
    <!-- 右侧：用户入口和投稿按钮 -->
       <!-- 右侧：用户头像、功能图标和投稿入口 -->
    <div class="right-section">
          <!-- 登录后展示头像悬停面板 -->
      <UserPopover v-if="tokenStore.token" />

      <!-- 未登录时保持默认头像，点击打开登录窗口 -->
      <button
        v-else
        class="avatar-button"
        type="button"
        aria-label="登录"
        @click="handleUserEntry"
      >
        <el-avatar :size="42" :src="defaultAvatar" />
      </button>

      <!-- 原项目这四个图标暂时只展示，没有绑定点击操作 -->
      <div class="user-icons">
        <button
  class="user-icon-button"
  type="button"
  title="消息"
  aria-label="打开消息"
  @click="handleMessages"
>
  <el-icon><Message /></el-icon>
</button>
        <el-icon title="动态"><Star /></el-icon>
        <el-icon title="收藏"><Collection /></el-icon>
        <el-icon title="历史记录"><Clock /></el-icon>
      </div>

      <!-- 继续使用已经完成的投稿逻辑 -->
      <button
        class="upload-button"
        type="button"
        @click="handleUpload"
      >
        <el-icon><VideoCamera /></el-icon>
        投稿
      </button>
    </div>
  </header>
  <!-- 登录弹窗 -->
    <LoginDialog
      :visible="loginDialogVisible"
      @update:visible="loginDialogVisible = $event"
    />
</template>




<script setup>

// 导入登录弹窗
import LoginDialog from './LoginDialog.vue'

// 导入登录令牌状态
import { useTokenStore } from '../stores/token.js'

// 导入当前用户资料接口
import { getCurrentUserInfo } from '../api/user.js'

// 导入当前用户资料状态
import { useUserInfoStore } from '../stores/userInfo.js'

// 导入搜索图标和路由跳转方法

import { useRoute, useRouter } from 'vue-router'

// 已登录用户的头像悬停面板
import UserPopover from './user/UserPopover.vue'

import {
  computed,
  ref,
  watch,
  nextTick,
  onMounted,
  onBeforeUnmount
} from 'vue'


// 搜索、用户功能入口和投稿图标，与原项目对应
import {
  Search,
  Clock,
  Message,
  Star,
  Collection,
  VideoCamera,
  Monitor
} from '@element-plus/icons-vue'
import { getSearchHistory, addSearchHistory, clearSearchHistory } from '../utils/searchHistory.js'

// 使用与个人中心相同的事件实例
import eventBus from '../utils/eventBus.js'

// 保存登录弹窗是否打开
const loginDialogVisible = ref(false)

// 其他组件可以通过事件通知顶部导航打开登录弹窗
const openLoginDialog = () => {
  loginDialogVisible.value = true
}

// 使用原项目相同的事件名称
eventBus.on('showLogin', openLoginDialog)

// 保存顶部搜索框输入的关键词
const searchKeyword = ref('')
const router = useRouter()

const route = useRoute()

// 原项目在页面开始滚动后，切换导航背景
const isScrolled = ref(false)

// 只有首页和番剧页有适合透明导航的轮播背景
const isBannerPage = computed(() => {
  return route.path === '/' || route.path === '/anime'
})

// 透明状态同时取决于当前页面和滚动位置
const isTransparent = computed(() => {
  return isBannerPage.value && !isScrolled.value
})

// 滚动事件只更新状态，具体外观交给 CSS 控制
const handleScroll = () => {
  isScrolled.value = window.scrollY > 0
}

onMounted(() => {
  // 页面刷新时可能恢复了滚动位置，需要先同步一次
  handleScroll()

  window.addEventListener('scroll', handleScroll, {
    passive: true
  })
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', handleScroll)

  // 移除当前组件注册的监听，避免重复响应
  eventBus.off('showLogin', openLoginDialog)
})

// 保存搜索历史及下拉面板状态
const searchHistory = ref([])
const showSearchHistory = ref(false)

// 原项目空输入时只展示最近5条，存储的历史记录仍保留10条
const displaySearchHistory = computed(() => {
  return searchHistory.value.slice(0, 5)
})

// 输入关键词时筛选已保存的历史
const filteredSearchHistory = computed(() => {
  const keyword = searchKeyword.value.trim().toLowerCase()

  if (!keyword) {
    return searchHistory.value
  }

  return searchHistory.value.filter(item =>
    item.toLowerCase().includes(keyword)
  )


})


// 将历史词拆成普通文字和匹配文字，供模板分别显示
const splitHistoryText = (text) => {
  const keyword = searchKeyword.value.trim()

  // 没有输入时，整条历史记录正常显示
  if (!keyword) {
    return [{ text, matched: false }]
  }

  const parts = []
  const lowerText = text.toLowerCase()
  const lowerKeyword = keyword.toLowerCase()
  let start = 0

  // 查找所有匹配位置，英文匹配时忽略大小写
  while (start < text.length) {
    const index = lowerText.indexOf(lowerKeyword, start)

    // 剩余文字没有匹配项，直接作为普通文字
    if (index === -1) {
      parts.push({ text: text.slice(start), matched: false })
      break
    }

    // 保存匹配位置前面的普通文字
    if (index > start) {
      parts.push({
        text: text.slice(start, index),
        matched: false
      })
    }

    // 保留原文字的大小写，并标记为匹配部分
    parts.push({
      text: text.slice(index, index + keyword.length),
      matched: true
    })

    start = index + keyword.length
  }

  return parts
}
// 输入框聚焦时读取最新的搜索历史
const openSearchHistory = () => {
  searchHistory.value = getSearchHistory()
  showSearchHistory.value = true
}

// 点击历史词后使用已有搜索流程
const selectSearchHistory = (keyword) => {
  searchKeyword.value = keyword
  showSearchHistory.value = false
  handleSearch()
}

// 清空本地搜索历史
const handleClearSearchHistory = () => {
  clearSearchHistory()
  searchHistory.value = []
}

// 搜索结果页打开或关键词变化时，同步顶部搜索框
watch(
  () => [route.path, route.query.keyword],
  ([path, keyword]) => {
    if (path === '/search') {
      searchKeyword.value = typeof keyword === 'string' ? keyword : ''
    } else {
      searchKeyword.value = ''
    }
  },
  { immediate: true }
)
// 跳转到搜索结果页
const handleSearch = () => {
  const keyword = searchKeyword.value.trim()

  // 不提交空关键词
  if (!keyword) {
    return
  }
  // 保存本次搜索关键词，供之后的搜索历史列表使用
  // 保存搜索历史并同步更新下拉列表状态
searchHistory.value = addSearchHistory(keyword)
showSearchHistory.value = false

  router.push({
    name: 'search',
    query: { keyword }
  })
}


// 获取当前登录状态
const tokenStore = useTokenStore()
// 顶部用户入口根据登录状态执行不同操作
const handleUserEntry = () => {
  // 未登录时，继续使用已有的登录弹窗
  if (!tokenStore.token) {
    loginDialogVisible.value = true
    return
  }
  // 消息入口复用现有私信页面，并在未登录时打开登录弹窗。
const handleMessages = () => {
  if (!tokenStore.token) {
    loginDialogVisible.value = true
    return
  }

  router.push({ name: 'chat' })
}

  // 已登录时，通过路由显示个人中心组件
  router.push({ name: 'user-center' })
}

// 顶部投稿入口：先检查登录，再通知个人中心打开抽屉
const handleUpload = async () => {
  if (!tokenStore.token) {
    loginDialogVisible.value = true
    return
  }

  // 等待路由跳转结束
  await router.push({ name: 'user-center' })

  // 等待个人中心挂载并注册事件监听，避免通知发送过早
  await nextTick()

  // 与接收方的事件名称完全一致
  eventBus.emit('openUploadDrawer')
}

// 获取共享的当前用户资料状态
const userInfoStore = useUserInfoStore()


// 用户没有头像时，使用原项目的默认头像
const defaultAvatar =
  'https://cube.elemecdn.com/3/7c/3ea6beec64369c2642b92c6726f1epng.png'

// 令牌变化时获取或清除当前用户资料
// 令牌变化时，获取用户资料或清除登录状态
watch(
  () => tokenStore.token,
  async (token) => {
    // 没有令牌时，清除旧用户资料
    if (!token) {
      userInfoStore.removeInfo()
      return
    }

    try {
      const response = await getCurrentUserInfo()

      // 请求期间可能发生退出或重新登录
      // 旧请求不能覆盖新账号的资料
      if (tokenStore.token !== token) return

      const result = response.data

      if (result.code !== 200 || !result.data) {
        throw new Error(result.message || '获取用户资料失败')
      }

      userInfoStore.setInfo(result.data)
    } catch (error) {
      // 只处理当前令牌对应的请求结果
      if (tokenStore.token !== token) return

      userInfoStore.removeInfo()

      // HTTP 401 表示服务器未接受当前登录凭证
      // 清除旧令牌，让头像入口恢复为点击登录
      if (error.response?.status === 401) {
        tokenStore.removeToken()
      }

      // 普通网络错误只清除资料，不直接退出登录
    }
  },
  { immediate: true }
)
</script>




<style scoped>
.site-header {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  z-index: 1000;

  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;

  width: 100%;
    /* 与 App.vue 为固定导航预留的高度一致 */
  height: 64px;
  box-sizing: border-box;
    padding: 0 24px;

  background: white;
}
.left-section, .nav-links, .right-section { display: flex; align-items: center; gap: 18px; }
/* 原项目的图标和文字横向排列 */
.logo {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  gap: 6px;
  color: #18191c;
  text-decoration: none;
}

.logo-text {
  font-size: 20px;
  font-weight: bold;
}

/* 粉色电视底座，尺寸沿用原项目 */
.tv-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  background: #fb7299;
}

.tv-icon .el-icon {
  color: #fff;
  font-size: 20px;
}
.nav-links a, .nav-links span, .right-section span { color: #333; text-decoration: none; }
/* 顶部搜索框和按钮 */
.search-form {
  display: flex;
  flex: 1;
  max-width: 520px;
}

.search-box {
  min-width: 0;
  flex: 1;
  padding: 9px 12px;
  border: 1px solid #ddd;
  border-right: 0;
  border-radius: 8px 0 0 8px;
}

/* 搜索框聚焦时用柔和的粉色边框代替浏览器默认黑色轮廓 */
.search-box:focus {
  outline: none;
  border-color: #fb7299;
  box-shadow: 0 0 0 2px rgb(251 114 153 / 18%);
}

.search-submit {
  display: flex;
  width: 44px;
  align-items: center;
  justify-content: center;
  border: 1px solid #fb7299;
  border-radius: 0 8px 8px 0;
  color: white;
  background: #fb7299;
  cursor: pointer;
}


/* 顶部登录入口 */
.login-button {
  padding: 0;
  border: 0;
  color: #333;
  background: transparent;
  cursor: pointer;
  font: inherit;
}

.login-button:hover {
  color: #fb7299;
}


/* 搜索历史下拉面板 */
.search-form {
  position: relative;
}

.search-history-dropdown {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  left: 0;
  z-index: 1100;
  padding: 8px;
  border: 1px solid #e3e5e7;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 4px 14px rgb(0 0 0 / 10%);
}

.search-history-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px;
  color: #61666d;
  font-size: 13px;
}

.search-history-header button {
  border: 0;
  color: #9499a0;
  background: transparent;
  cursor: pointer;
}

.search-history-item {
  display: flex;
  width: 100%;
  align-items: center;
  gap: 8px;
  padding: 9px 8px;
  border: 0;
  color: #333;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.search-history-item:hover {
  background: #f6f7f8;
}



/* 头像入口保持圆形，不使用普通按钮的粉色背景 */
.avatar-button {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 50px;
  height: 50px;
  padding: 4px;
  border: 0;
  border-radius: 50%;
  background: transparent;
  cursor: pointer;
}

.avatar-button :deep(.el-avatar) {
  border: 2px solid #fff;
  transition: transform 0.2s;
}

.avatar-button:hover :deep(.el-avatar) {
  transform: scale(1.08);
}

.avatar-button:focus-visible {
  outline: 2px solid #fb7299;
  outline-offset: 2px;
}

/* 原项目头像旁边的四个功能图标 */
.user-icons {
  display: flex;
  align-items: center;
  gap: 20px;
  color: #61666d;
  font-size: 18px;
}

/* 粉色背景只应用于投稿按钮 */
.upload-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 9px 18px;
  border: 0;
  border-radius: 6px;
  background: #fb7299;
  color: #fff;
  font: inherit;
  cursor: pointer;
}

.upload-button:hover {
  background: #fc8bab;
}


/* 白底状态下使用原项目的轻阴影 */
.site-header {
  isolation: isolate;
  background: rgb(255 255 255 / 98%);
  box-shadow: 0 2px 8px rgb(0 0 0 / 6%);
  transition:
    background-color 0.3s,
    box-shadow 0.3s;
}

/* 页面顶部让轮播背景透出来 */
.site-header.is-transparent {
  background: transparent;
  box-shadow: none;
}

/* 原项目的顶部渐变遮罩，帮助白色文字保持清晰 */
.site-header.is-transparent::before {
  position: absolute;
  top: 0;
  right: 0;
  left: 0;
  z-index: -1;
  height: 100px;
  background: linear-gradient(
    to bottom,
    rgb(0 0 0 / 40%),
    rgb(0 0 0 / 20%) 50%,
    transparent
  );
  pointer-events: none;
  content: '';
}

/* 只调整导航本身，不改变用户弹层中的文字 */
.site-header.is-transparent .logo,
.site-header.is-transparent .nav-links a,
.site-header.is-transparent .nav-links span,
.site-header.is-transparent .user-icons {
  color: #fff;
  text-shadow: 0 1px 4px rgb(0 0 0 / 30%);
}

.site-header .nav-links a:hover {
  color: #fb7299;
}


/* 菜单占满64px导航高度，底线贴近导航底部 */
.nav-links {
  align-self: stretch;
}

.nav-links .nav-item {
  position: relative;
  display: inline-flex;
  align-items: center;
  box-sizing: border-box;
  height: 64px;
  padding: 0 12px;
  font-size: 14px;
  font-weight: 500;
  transition:
    color 0.3s,
    background-color 0.3s;
}

/* 原项目选中导航使用粉色文字和底部横线 */
/* 选择器优先级高于透明导航的白色文字规则 */
.site-header .nav-links .nav-item.active {
  color: #fb7299;
}

.nav-links .nav-item.active::after {
  position: absolute;
  right: 0;
  bottom: 1px;
  left: 0;
  height: 2px;
  background: #fb7299;
  content: '';
}

/* 白底导航下，悬停和选中时显示浅灰背景 */
.nav-links a.nav-item:hover,
.nav-links a.nav-item.active {
  background: rgb(0 0 0 / 5%);
}

/* 透明导航下，背景改成半透明白色 */
.site-header.is-transparent .nav-links a.nav-item:hover,
.site-header.is-transparent .nav-links a.nav-item.active {
  background: rgb(255 255 255 / 20%);
}

.site-header .nav-links a.nav-item:hover {
  color: #fb7299;
}

/* 长历史词使用省略号，避免撑出下拉面板 */
.search-history-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 突出显示建议中与输入内容匹配的文字 */
.keyword-highlight {
  color: #00aeec;
  font-weight: 500;
}


/* 历史标签横向排列，宽度不足时自动换行 */
.history-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 8px 16px;
}

/* 与原项目一致的浅灰色圆角标签 */
.history-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  box-sizing: border-box;
  max-width: 100%;
  padding: 6px 12px;
  border: 1px solid #e3e5e7;
  border-radius: 16px;
  background: #f6f7f8;
  color: #18191c;
  font: inherit;
  font-size: 13px;
  cursor: pointer;
  transition: background 0.2s, border-color 0.2s;
}

.history-tag .el-icon {
  flex-shrink: 0;
  color: #9499a0;
  font-size: 14px;
}

.history-tag:hover {
  border-color: #00aeec;
  background: #f1f2f3;
}

.user-icon-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 0;
  color: inherit;
  background: transparent;
  font: inherit;
  cursor: pointer;
}

.user-icon-button:hover,
.user-icon-button:focus-visible {
  color: #fb7299;
}
</style>