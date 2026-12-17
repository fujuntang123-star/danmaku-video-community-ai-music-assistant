<template>
  <div class="user-center">
    <!-- 原项目的顶部用户资料区域 -->
    <div class="user-header">
      <!-- 背景与资料内容分开，避免背景影响内容布局 -->
      <div class="header-bg"></div>

      <div class="user-info-card">
        <!-- 上半部分：头像、昵称、账号和简介 -->
        <div class="user-basic">
          <div class="avatar-wrap">
            <el-avatar
              :size="120"
              :src="userInfo.userPic || defaultAvatar"
            />

            <!-- 原项目中的等级标签是固定展示 -->
            <div class="level-tag">LV6</div>
          </div>

          <div class="user-detail">
            <div class="name-row">
              <h1 class="username">
                {{ userInfo.nickname || userInfo.username || '用户' }}
              </h1>

              <!-- 切换到资料编辑模块 -->
              <el-button
                size="small"
                class="edit-btn"
                @click="goToEditProfile"
              >
                <el-icon><Edit /></el-icon>
                编辑资料
              </el-button>
            </div>

            <div class="user-id">
              账号：{{ userInfo.username }}
            </div>

            <div class="user-intro">
              个人简介：{{ userInfo.introduction || '这个人很懒什么都没写' }}
            </div>
          </div>
        </div>

        <!-- 下半部分：循环展示用户统计 -->
        <div class="user-stats">
          <div class="stat-group">
            <div
              v-for="stat in userStats"
              :key="stat.label"
              class="stat-item"
            >
              <div class="num">{{ stat.num }}</div>
              <div class="label">{{ stat.label }}</div>
            </div>
          </div>
        </div>
      </div>
    </div>

       <!-- 内容区域：左侧导航与右侧功能模块 -->
    <div class="content-wrap">
      <div class="content-main">
        <nav class="side-nav" aria-label="个人中心导航">
          <!-- 根据导航数组生成菜单按钮 -->
          <button
            v-for="item in navItems"
            :key="item.name"
            class="nav-item"
            type="button"
            :class="{ active: currentNav === item.name }"
            :aria-pressed="currentNav === item.name"
            @click="handleNavClick(item)"
          >
            <el-icon>
              <!-- 根据每个导航项保存的组件，显示对应图标 -->
              <component :is="item.icon" />
            </el-icon>

            <span>{{ item.label }}</span>
          </button>
        </nav>

        <main class="main-content">
          <!-- 已经完成的资料编辑功能 -->
          <EditUserInformation
            v-if="currentNav === 'edit-profile'"
          />

                  <!-- 选择视频导航时，创建组件并查询当前用户的视频 -->
        <!-- ref 获取组件实例，配合子组件 defineExpose 调用方法 -->
            <UserVideoContent
            v-else-if="currentNav === 'videos'"
            ref="videoContentRef"
            />
                  <!-- 管理员的番剧管理区域 -->
          <template v-else-if="currentNav === 'anime' && isAdmin">
            <!-- 没有选择番剧时，显示番剧列表 -->
            <AnimeManageContent
              v-if="currentAnimeId === null"
              @select-anime="handleAnimeSelect"
            />

            <!-- 选择番剧后，把编号传给剧集管理组件 -->
            <AnimeEpisodeManager
              v-else
              :anime-id="currentAnimeId"
              @update="handleBackToAnimeList"
            />
          </template>
                      <!-- 专栏栏目显示分类管理；其他暂未接通的栏目保留空状态 -->
            <CategoryManageContent
              v-else-if="currentNav === 'articles'"
            />

            <PromptVersionManager
              v-else-if="currentNav === 'prompt-versions' && isAdmin"
            />
                        <RetrievalReportHistory
              v-else-if="currentNav === 'retrieval-history' && isAdmin"
            />
                        <ConversationSnapshots
              v-else-if="currentNav === 'conversation-snapshots' && isAdmin"
            />
                        <DailyQuotaManager
              v-else-if="currentNav === 'daily-quota' && isAdmin"
            />
                        <CostReportHistory
              v-else-if="currentNav === 'cost-report-history' && isAdmin"
            />
            <ModelConnectionPanel v-else-if="currentNav === 'model-connections' && isAdmin" />
            <div v-else class="empty-state">
              <el-empty :description="emptyText" />
            </div>
        </main>
      </div>
    </div>
  </div>
</template>




<script setup>

// nextTick 等待组件更新完成，生命周期方法负责订阅和清理事件
import {
  computed,
  ref,
  nextTick,
  onMounted,
  onBeforeUnmount
} from 'vue'

// 选中番剧后显示的剧集管理组件
import AnimeEpisodeManager from '../anime/AnimeEpisodeManager.vue'

// 接收顶部导航发出的投稿通知
import eventBus from '../../utils/eventBus.js'
// 导入当前用户的视频管理组件
import UserVideoContent from './UserVideoContent.vue'

// 导入左侧导航使用的图标
import {
  Edit,
  VideoCamera,
  Collection,
  Star,
  Document,
  ChatDotRound,
  Film
} from '@element-plus/icons-vue'

// 导入已经存在的用户资料状态
import { useUserInfoStore } from '../../stores/userInfo.js'

// 导入你上一轮完成的资料编辑组件
import EditUserInformation from './EditUserInformation.vue'

// 管理员使用的番剧管理组件
import AnimeManageContent from '../AnimeManageContent.vue'
import CategoryManageContent from './CategoryManageContent.vue'
import PromptVersionManager from './PromptVersionManager.vue'
import RetrievalReportHistory from './RetrievalReportHistory.vue'
import ConversationSnapshots from './ConversationSnapshots.vue'
import DailyQuotaManager from './DailyQuotaManager.vue'
import ModelConnectionPanel from './ModelConnectionPanel.vue'
import CostReportHistory from './CostReportHistory.vue'
// 获取共享的用户资料状态
const userInfoStore = useUserInfoStore()

// 使用 computed 读取最新资料
// 编辑组件调用 setInfo() 后，这里会自动得到更新后的对象
const userInfo = computed(() => userInfoStore.info || {})

// 与原项目一致，进入个人中心时默认展示视频管理
const currentNav = ref('videos')

// null 表示显示番剧列表；有编号时显示该番剧的剧集管理
const currentAnimeId = ref(null)

// 接收番剧列表传来的选择通知
const handleAnimeSelect = (animeId) => {
  currentAnimeId.value = animeId
}

// 接收剧集管理组件传来的返回通知
const handleBackToAnimeList = () => {
  currentAnimeId.value = null
}

// 保存视频组件实例，用来调用它开放的方法
const videoContentRef = ref(null)

// 收到投稿通知后，先切换到视频模块，再打开发布抽屉
const handleUploadRequest = async () => {
  currentNav.value = 'videos'

  // 如果原来显示编辑资料，此时视频组件还没有创建
  // 等待 Vue 更新模板后，才能取得组件实例
  await nextTick()

  videoContentRef.value?.openPublishDrawer()
}

// 用户面板可以指定进入视频管理或编辑资料
const handleCenterNavRequest = (navName) => {
  if (navName === 'videos' || navName === 'edit-profile') {
    currentNav.value = navName
  }
}

// 同时监听顶部投稿和用户菜单的通知
onMounted(() => {
  eventBus.on('openUploadDrawer', handleUploadRequest)
  eventBus.on('selectUserCenterNav', handleCenterNavRequest)
})

// 离开个人中心时分别清理监听
onBeforeUnmount(() => {
  eventBus.off('openUploadDrawer', handleUploadRequest)
  eventBus.off('selectUserCenterNav', handleCenterNavRequest)
})

// 普通用户的导航项目，顺序与原项目一致
// name 用来判断当前模块，label 用来展示中文名称
// 普通用户和管理员都拥有的菜单
const baseNavItems = [
  { name: 'videos', label: '视频', icon: VideoCamera },
  { name: 'favorites', label: '收藏', icon: Collection },
  { name: 'likes', label: '点赞', icon: Star },
  { name: 'articles', label: '专栏', icon: Document },
  { name: 'comments', label: '评论', icon: ChatDotRound },
  { name: 'edit-profile', label: '编辑资料', icon: Edit }
]

// 角色读取后端返回的用户资料，与原项目一致
const isAdmin = computed(() => userInfo.value.role === 'admin')

// 管理员在“视频”后面多出一个“番剧管理”
const navItems = computed(() => {
  if (!isAdmin.value) {
    return baseNavItems
  }

  return [
    baseNavItems[0],
    { name: 'anime', label: '番剧管理', icon: Film },
    { name: 'model-connections', label: '模型连接', icon: Document },
    { name: 'prompt-versions', label: '提示词管理', icon: Document },
    { name: 'retrieval-history', label: '检索评测历史', icon: Document },
    { name: 'conversation-snapshots', label: '会话快照', icon: Document },
        { name: 'daily-quota', label: '费用保护', icon: Document },
            { name: 'cost-report-history', label: '成本评测历史', icon: Document },
    ...baseNavItems.slice(1)
  ]
})

// 点击导航只修改当前模块，不跳转整个页面
const handleNavClick = (item) => {
  currentNav.value = item.name
}

// 原项目的这四个栏目目前使用空状态展示
const emptyText = computed(() => {
  const descriptions = {
    favorites: '还没有收藏任何内容',
    likes: '还没有点赞过内容',
    articles: '还没有发布过专栏文章',
    comments: '还没有发表过评论'
  }

  return descriptions[currentNav.value] || ''
})

// 用户尚未设置头像时，使用与原项目一致的默认头像
const defaultAvatar =
  'https://cube.elemecdn.com/3/7c/3ea6beec64369c2642b92c6726f1epng.png'

// 根据最新用户资料实时生成统计数据
const userStats = computed(() => [
  {
    num: userInfo.value.followCount ?? 0,
    label: '关注'
  },
  {
    num: userInfo.value.fansCount ?? 0,
    label: '粉丝'
  },
  {
    // 原项目当前没有真实获赞接口，保留展示值
    num: userInfo.value.likesCount ?? 0,
    label: '获赞'
  },
  {
    // 原项目当前没有真实播放量接口，保留展示值
    num: userInfo.value.playCount ?? 0,
    label: '播放量'
  }
])

// 顶部按钮和后面的左侧导航，将通过同一个变量切换内容
const goToEditProfile = () => {
  currentNav.value = 'edit-profile'
}
</script>




<style scoped>
/* 让宽度和高度包含内边距，避免内容超出容器 */
.user-center,
.user-center * {
  box-sizing: border-box;
}

/* 个人中心页面底色 */
.user-center {
  min-height: calc(100vh - 64px);
  background-color: #f1f2f3;
}

/* 顶部资料卡，沿用原项目的高度和背景 */
.user-header {
  position: relative;
  height: 280px;
  margin-bottom: 20px;
  overflow: hidden;
  color: #18191c;
  background: #fff;
  box-shadow: 0 2px 4px rgb(0 0 0 / 5%);
}

/* 背景单独铺满整个头部 */
.header-bg {
  position: absolute;
  inset: 0;
  background: linear-gradient(to bottom, #f6f7f8, #fff);
}

/* 限制资料内容宽度，并在页面中水平居中 */
.user-info-card {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  width: 100%;
  max-width: 1100px;
  height: 100%;
  margin: 0 auto;
  padding: 20px 40px;
}

/* 头像和文字横向排列 */
.user-basic {
  display: flex;
  align-items: flex-start;
  gap: 32px;
  padding-top: 20px;
}

.avatar-wrap {
  position: relative;
  flex-shrink: 0;
}

/* deep 用于调整 Element Plus 组件内部的头像元素 */
.avatar-wrap :deep(.el-avatar) {
  border: 4px solid #fff;
  box-shadow: 0 4px 8px rgb(0 0 0 / 10%);
}

/* 等级标签定位到头像底部中间 */
.level-tag {
  position: absolute;
  bottom: -1px;
  left: 50%;
  transform: translateX(-50%);
  padding: 2px 8px;
  border-radius: 4px;
  background: #ff6699;
  color: #fff;
  font-size: 12px;
  font-weight: bold;
}

/* 文字区域占据头像以外的剩余空间 */
.user-detail {
  flex: 1;
  min-width: 0;
}

.name-row {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 12px;
}

.username {
  max-width: 100%;
  margin: 0;
  overflow: hidden;
  color: #18191c;
  font-size: 26px;
  font-weight: bold;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 编辑按钮保留原项目的灰底和粉色悬停效果 */
.edit-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
  padding: 8px 16px;
  border: 1px solid #e3e5e7;
  border-radius: 4px;
  background: #f4f5f7;
  color: #61666d;
}

.edit-btn:hover {
  border-color: #fb7299;
  background: #fb7299;
  color: #fff;
}

.user-id {
  margin-bottom: 11px;
  color: #61666d;
  font-size: 18px;
}

.user-intro {
  max-width: 600px;
  color: #61666d;
  font-size: 14px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

/* 统计数据与上方资料之间添加分隔线 */
.user-stats {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid #e3e5e7;
}

.stat-group {
  display: flex;
  justify-content: center;
  gap: 60px;
  padding-bottom: 16px;
}

.stat-item {
  min-width: 80px;
  text-align: center;
}

.num {
  margin-bottom: 4px;
  color: #18191c;
  font-size: 22px;
  font-weight: bold;
}

.label {
  color: #61666d;
  font-size: 13px;
}

/* 保留原项目内容区域的结构，后面在这里加入左侧导航 */
.content-wrap {
  min-height: calc(100vh - 364px);
  background: #fff;
}

.content-main {
  display: flex;
  gap: 24px;
  padding: 20px;
}

.main-content {
  flex: 1;
  min-width: 0;
  min-height: 400px;
  padding: 24px;
  border-radius: 8px;
  background: #fff;
}

/* 左侧导航固定宽度，右侧使用已有的 flex: 1 占据剩余空间 */
.side-nav {
  position: sticky;
  top: 84px;
  align-self: flex-start;
  flex-shrink: 0;
  width: 200px;
  padding: 16px;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 4px rgb(0 0 0 / 10%);
}

/* 导航按钮采用原项目的图标、文字横向排列方式 */
.nav-item {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  padding: 12px 16px;
  border: 0;
  border-radius: 4px;
  background: #fff;
  color: #666;
  font: inherit;
  font-size: 14px;
  text-align: left;
  cursor: pointer;
  box-shadow: 0 1px 2px rgb(0 0 0 / 5%);
  transition:
    background-color 0.2s,
    color 0.2s;
}

/* 鼠标悬停时，使用浅灰背景和粉色文字 */
.nav-item:hover {
  background: #f6f7f8;
  color: #fb7299;
}

/* 当前选中的菜单使用原项目的浅粉背景 */
.nav-item.active {
  background: #fff1f5;
  color: #fb7299;
  font-weight: 500;
  box-shadow: 0 2px 4px rgb(0 0 0 / 10%);
}

/* 键盘操作时也能看清当前聚焦的按钮 */
.nav-item:focus-visible {
  outline: 2px solid #fb7299;
  outline-offset: 2px;
}

.nav-item .el-icon {
  flex-shrink: 0;
  font-size: 18px;
}

/* 原项目其他栏目的空状态居中显示 */
.empty-state {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 300px;
}

/* 视频模块接入前的进度说明 */
.pending-content {
  padding: 20px;
}

.pending-content h2 {
  margin: 0 0 12px;
  color: #18191c;
  font-size: 20px;
}

.pending-content p {
  color: #61666d;
  font-size: 14px;
}
</style>
