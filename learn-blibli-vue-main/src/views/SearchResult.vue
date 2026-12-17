<template>
  <main class="search-page">
    <!-- 显示搜索关键词和结果数量 -->
    <header class="search-heading">
      <div>
        <h1>搜索结果</h1>
                <!-- 只有视频分类的数量来自真实搜索结果 -->
       <p v-if="currentType === 'video'">
  “{{ keyword }}” 共找到 {{ total }} 个视频
</p>
<p v-else-if="currentType === 'user'">
  “{{ keyword }}” 共找到 {{ total }} 个用户
</p>
<p v-else-if="currentType === 'anime'">
  “{{ keyword }}” 共找到 {{ total }} 部番剧
</p>
<p v-else>搜索关键词：“{{ keyword }}”</p>
      </div>
      
    </header>
    <!-- 原项目的搜索分类导航 -->
      <!-- 左侧切换搜索分类，右侧展示原项目的排序选项 -->
    <nav class="search-nav" aria-label="搜索分类">
      <div class="nav-items">
        <button
          v-for="item in navItems"
          :key="item.type"
          class="nav-item"
          type="button"
          :class="{ active: currentType === item.type }"
          :aria-pressed="currentType === item.type"
          @click="switchType(item.type)"
        >
          {{ item.name }}
        </button>
      </div>

      <div class="filter-options">
        <!-- v-model 只更新 sortBy，原项目没有绑定排序请求 -->
        <el-select
          v-model="sortBy"
          placeholder="排序方式"
          size="small"
          aria-label="排序方式"
        >
          <el-option label="综合排序" value="default" />
          <el-option label="最多播放" value="play" />
          <el-option label="最新发布" value="pubdate" />
          <el-option label="最多弹幕" value="danmaku" />
        </el-select>
      </div>
    </nav>
        <!-- 其他分类保留入口，后端阶段再接入真实搜索 -->
   <el-empty
  v-if="currentType === 'live'"
  :description="categoryMessage"
/>

    <!-- 视频搜索结果加载中 -->
    <div v-else-if="loading" class="search-state">
      {{ currentType === 'user'
  ? '正在搜索用户...'
  : currentType === 'anime'
    ? '正在搜索番剧...'
    : '正在搜索视频...' }}
    </div>

    <!-- 搜索失败 -->
    <div v-else-if="errorMessage" class="search-state error-state">
      {{ errorMessage }}
    </div>

    <section
  v-else-if="currentType === 'anime' && animeResults.length > 0"
  class="anime-result-list"
>
  <button
    v-for="anime in animeResults"
    :key="anime.animeId"
    class="anime-result-item"
    type="button"
    @click="openAnime(anime.animeId)"
  >
    <el-image
      class="anime-result-cover"
      :src="anime.coverImage"
      :alt="anime.title"
      fit="cover"
    >
      <template #error>
        <div class="image-placeholder">
          <el-icon><Picture /></el-icon>
        </div>
      </template>
    </el-image>

    <div class="anime-result-info">
      <h2 class="anime-result-title">{{ anime.title }}</h2>
      <p class="anime-result-description">
        {{ anime.description || '暂无简介' }}
      </p>
      <div class="anime-result-meta">
        <span>{{ animeStatusLabel(anime.status) }}</span>
        <span>{{ anime.releaseDate || '首播日期待定' }}</span>
      </div>
    </div>
  </button>
</section>
    <section
  v-else-if="currentType === 'user' && users.length > 0"
  class="user-list"
>
  <article
    v-for="user in users"
    :key="user.id"
    class="user-item"
  >
    <el-avatar
      :size="48"
      :src="user.userPic || defaultAvatar"
    />

    <div class="user-info">
      <div class="user-name">
        {{ user.nickname || user.username }}
      </div>

      <div class="user-account">
        {{ user.username }}
      </div>

      <div class="user-signature">
        {{ user.introduction || '暂未填写个人简介' }}
      </div>

      <div class="user-stats">
        <span>粉丝：{{ (user.fansCount || 0).toLocaleString() }}</span>
        <span>投稿：{{ (user.videoCount || 0).toLocaleString() }}</span>
      </div>
    </div>

    <el-button
      type="primary"
      size="small"
      @click.stop="openUserHome(user.username)"
    >
      查看主页
    </el-button>
  </article>
</section>
        <!-- 原项目的视频搜索结果使用网格卡片 -->
    <section
  v-else-if="currentType === 'video' && videos.length > 0"
  class="video-list"
>
      <article
        v-for="video in videos"
        :key="video.id"
        class="video-item"
        @click="openVideo(video.id)"
      >
        <!-- 封面区域固定16:9，加载失败时显示占位图标 -->
        <div class="video-cover">
          <el-image
            :src="video.cover"
            :alt="video.title"
            fit="cover"
          >
            <template #placeholder>
              <div class="image-placeholder">
                <el-icon><Picture /></el-icon>
              </div>
            </template>

            <template #error>
              <div class="image-placeholder">
                <el-icon><Picture /></el-icon>
              </div>
            </template>
          </el-image>
        </div>

        <div class="video-info">
          <h2 class="video-title">{{ video.title }}</h2>

          <!-- 原项目这一处展示的也是视频标题 -->
          <div class="video-meta">
            <div class="content-preview">
              {{ video.title }}
            </div>
          </div>

          <!-- UP主头像、用户名和发布日期 -->
          <div class="uploader-info">
            <el-avatar
              :size="24"
              :src="video.userPic || defaultAvatar"
            />

            <span
              class="uploader-name"
              :title="video.username || '用户未设置用户名'"
            >
              {{ video.username || '用户未设置用户名' }}
            </span>

            <span class="upload-time">
              <el-icon><Clock /></el-icon>
              {{ formatDate(video.createTime) }}
            </span>
          </div>
        </div>
      </article>
    </section>

    <!-- 搜索完成但没有结果 -->
<el-empty
  v-else
  :description="
    currentType === 'user'
      ? '没有找到相关用户'
      : currentType === 'anime'
        ? '没有找到相关番剧'
        : '没有找到相关视频'
  "
/>

    <el-pagination
  v-if="['video', 'user', 'anime'].includes(currentType) && total > pageSize"
  v-model:current-page="pageNum"
  :page-size="pageSize"
  :total="total"
  layout="prev, pager, next"
  background
  @current-change="loadSearchResults"
/>
  </main>
</template>

<script setup>
// 导入路由、响应式状态和监听方法
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  searchVideos,
  searchUsers,
  searchAnime
} from '../api/search.js'
// 使用公共工具显示视频发布时间
import { formatDate } from '../utils/format.js'
// 封面占位图标和发布时间图标
import { Picture, Clock } from '@element-plus/icons-vue'

// 获取当前路由和页面跳转方法
const route = useRoute()
const router = useRouter()

// UP主未设置头像时，使用项目已有的默认头像
const defaultAvatar =
  'https://cube.elemecdn.com/3/7c/3ea6beec64369c2642b92c6726f1epng.png'

// 从 URL 查询参数中读取搜索关键词
const keyword = computed(() => String(route.query.keyword || '').trim())

const videos = ref([])
const animeResults = ref([])
const users = ref([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(20)


// 分类名称和顺序与原项目一致
const navItems = [
  { name: '视频', type: 'video' },
  { name: '用户', type: 'user' },
  { name: '番剧', type: 'anime' },
  { name: '直播', type: 'live' }
]

// 默认展示视频搜索结果
const currentType = ref('video')

// 保存排序下拉框的选择，与原项目保持一致
// 当前只控制选中项，尚未接入实际排序
const sortBy = ref('default')

// 非视频分类暂时展示明确说明，等待后端接口补全
const categoryMessage = computed(() => {
  const item = navItems.find(item => item.type === currentType.value)

  return `${item?.name || ''}搜索接口尚未接入`
})

// 切换分类只重置页码，不改变搜索关键词
const switchType = (type) => {
  if (currentType.value === type) return

  currentType.value = type
  pageNum.value = 1

  // 切换任何分类时，都让上一次搜索失效
  // 根据当前分类请求视频或用户数据
  loadSearchResults()
}

// 保存请求状态和错误提示
const loading = ref(false)
const errorMessage = ref('')

// 每次搜索递增，只有最后一次请求可以更新页面
let latestSearchRequest = 0

// 离开搜索页时，使尚未返回的请求失效
onBeforeUnmount(() => {
  latestSearchRequest += 1
})

// 请求当前分类对应的视频或用户列表
const loadSearchResults = async () => {
  const requestId = ++latestSearchRequest
  const type = currentType.value

  // 番剧和直播暂时没有搜索接口
  if (!['video', 'user', 'anime'].includes(type)) {
    videos.value = []
    users.value = []
    total.value = 0
    animeResults.value = []
    loading.value = false
    errorMessage.value = ''
    return
  }

if (!keyword.value) {
  videos.value = []
  users.value = []
  animeResults.value = []
  total.value = 0
  loading.value = false
  errorMessage.value = ''
  return
}

  loading.value = true
  errorMessage.value = ''

  try {
    const searchRequest = type === 'user'
  ? searchUsers
  : type === 'anime'
    ? searchAnime
    : searchVideos
    const response = await searchRequest({
      keyword: keyword.value,
      pageNum: pageNum.value,
      pageSize: pageSize.value
    })

    // 忽略切换分类或关键词后返回的旧请求
    if (requestId !== latestSearchRequest) return

    const result = response.data

    if (result?.code !== 200) {
      throw new Error(result?.message || '搜索失败')
    }

    const pageData = result.data || {}
    animeResults.value =type === 'anime' && Array.isArray(pageData.items)
    ? pageData.items
    : []
    videos.value = type === 'video' && Array.isArray(pageData.items)
      ? pageData.items
      : []
    users.value = type === 'user' && Array.isArray(pageData.items)
      ? pageData.items
      : []
    total.value = Number(pageData.total) || 0
  } catch (error) {
    if (requestId !== latestSearchRequest) return

    console.error(
  `搜索${type === 'user' ? '用户' : type === 'anime' ? '番剧' : '视频'}失败:`,
  error
)
    videos.value = []
users.value = []
animeResults.value = []
total.value = 0
errorMessage.value =
      error.response?.data?.message ||
      error.message ||
      '搜索失败，请稍后重试'
  } finally {
    if (requestId === latestSearchRequest) {
      loading.value = false
    }
  }
}

// 关键词变化时回到第一页并重新搜索
watch(
  keyword,
  () => {
    pageNum.value = 1
    loadSearchResults()
  },
  { immediate: true }
)

const openVideo = (videoId) => {
  router.push({
    name: 'video-detail',
    params: { id: videoId }
  })
}

const openUserHome = (username) => {
  if (!username) return

  router.push({
    name: 'user-home',
    query: { username }
  })
}

const openAnime = (animeId) => {
  if (animeId == null) return

  router.push({
    name: 'anime-detail',
    params: { id: animeId }
  })
}

const animeStatusLabel = (status) => {
  const labels = {
    ongoing: '连载中',
    completed: '已完结',
    hiatus: '暂停'
  }

  return labels[status] || '状态未知'
}
</script>

<style scoped>
/* 搜索结果页面的主体布局 */
.search-page {
  width: 100%;
  max-width: 1100px;
  min-height: calc(100vh - 64px);
  box-sizing: border-box;
  margin: 0 auto;
  padding: 28px 24px;
}

/* 搜索标题、结果数量和分类标记 */
.search-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid #e3e5e7;
}

.search-heading h1 {
  margin: 0 0 8px;
  color: #18191c;
  font-size: 22px;
}

.search-heading p {
  margin: 0;
  color: #9499a0;
  font-size: 14px;
}



/* 搜索状态提示 */
.search-state {
  padding: 48px 16px;
  color: #61666d;
  text-align: center;
}

.error-state {
  color: #d03050;
}

/* 原项目使用网格，每张卡片最小宽度260px */
.video-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 20px;
}

.video-item {
  min-width: 0;
  overflow: hidden;
  border-radius: 8px;
  background: #fff;
  cursor: pointer;
  transition:
    transform 0.3s,
    box-shadow 0.3s;
}

/* 沿用原项目的上移效果与蓝色标题 */
.video-item:hover {
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgb(0 0 0 / 10%);
}

.video-item:hover .video-title {
  color: #00aeec;
}

/* 图片比例固定，避免不同封面撑出不同高度 */
.video-cover {
  width: 100%;
  aspect-ratio: 16 / 9;
  overflow: hidden;
  background: #f1f2f3;
}

.video-cover .el-image {
  display: block;
  width: 100%;
  height: 100%;
}

.image-placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  color: #9499a0;
  background: #f1f2f3;
  font-size: 28px;
}

.video-info {
  padding: 12px;
}

/* 标题最多显示两行 */
.video-title {
  display: -webkit-box;
  margin: 0 0 8px;
  overflow: hidden;
  color: #18191c;
  font-size: 14px;
  font-weight: 500;
  line-height: 1.4;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.video-meta {
  margin-bottom: 8px;
}

.content-preview {
  display: -webkit-box;
  overflow: hidden;
  color: #61666d;
  font-size: 13px;
  line-height: 1.5;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

/* 底部资料横向排列，用户名使用剩余空间 */
.uploader-info {
  display: flex;
  align-items: center;
  gap: 8px;
}

.uploader-info .el-avatar {
  flex-shrink: 0;
}

.uploader-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  color: #9499a0;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.upload-time {
  display: flex;
  align-items: center;
  flex-shrink: 0;
  gap: 4px;
  color: #9499a0;
  font-size: 13px;
}

.upload-time .el-icon {
  font-size: 14px;
}

/* 搜索分页在结果下方居中 */
.search-page > .el-pagination {
  justify-content: center;
  margin: 32px 0;
}

/* 沿用原项目的白色分类导航卡片 */
.search-nav {
  display: flex;
  align-items: center;
  min-height: 56px;
  padding: 0 20px;
  margin-bottom: 20px;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 8px rgb(0 0 0 / 6%);
    /* 分类靠左，排序下拉框靠右 */
  justify-content: space-between;
  gap: 24px;
}

.nav-items {
  display: flex;
  align-items: center;
  gap: 32px;
}

/* 使用按钮承载点击，清除浏览器默认按钮外观 */
.nav-item {
  position: relative;
  padding: 6px 0;
  border: 0;
  background: transparent;
  color: #18191c;
  font: inherit;
  font-size: 16px;
  cursor: pointer;
}

/* 原项目选中项使用蓝色文字和底部横线 */
.nav-item.active {
  color: #00aeec;
  font-weight: 500;
}

.nav-item.active::after {
  position: absolute;
  right: 0;
  bottom: -1px;
  left: 0;
  height: 2px;
  background: #00aeec;
  content: '';
}

.nav-item:hover {
  color: #00aeec;
}

.nav-item:focus-visible {
  outline: 2px solid #00aeec;
  outline-offset: 4px;
}

/* 给排序选择框明确宽度，避免被分类按钮挤压 */
.filter-options {
  flex-shrink: 0;
  width: 140px;
}

.filter-options .el-select {
  width: 100%;
}

.user-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.user-item {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px;
  border-radius: 8px;
  background: #fff;
}

.user-item .el-avatar {
  flex-shrink: 0;
}

.user-info {
  flex: 1;
  min-width: 0;
}

.user-name {
  margin-bottom: 4px;
  color: #18191c;
  font-size: 16px;
  font-weight: 500;
  overflow-wrap: anywhere;
}

.user-account,
.user-signature {
  overflow: hidden;
  color: #61666d;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-signature {
  margin: 4px 0 8px;
}

.user-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  color: #9499a0;
  font-size: 13px;
}

.user-item .el-button {
  flex-shrink: 0;
}

.anime-result-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 16px;
}

.anime-result-item {
  display: flex;
  width: 100%;
  min-width: 0;
  gap: 12px;
  padding: 12px;
  border: 0;
  border-radius: 8px;
  background: #fff;
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.anime-result-item:hover {
  box-shadow: 0 4px 12px rgb(0 0 0 / 10%);
}

.anime-result-cover {
  width: 96px;
  aspect-ratio: 3 / 4;
  flex: 0 0 96px;
  overflow: hidden;
  background: #f1f2f3;
}

.anime-result-info {
  flex: 1;
  min-width: 0;
}

.anime-result-title {
  display: -webkit-box;
  margin: 0 0 8px;
  overflow: hidden;
  color: #18191c;
  font-size: 16px;
  line-height: 1.4;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.anime-result-description {
  display: -webkit-box;
  margin: 0 0 10px;
  overflow: hidden;
  color: #61666d;
  font-size: 13px;
  line-height: 1.5;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
}

.anime-result-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 14px;
  color: #9499a0;
  font-size: 12px;
}
</style>