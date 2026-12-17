<template>
  <div class="anime">
    <!-- 轮播图区域 -->
    <div class="banner-section">
              <div v-if="bannerLoading" class="banner-state">
          正在加载番剧轮播...
        </div>

        <div v-else-if="bannerError" class="banner-state">
          <span>番剧轮播加载失败</span>
          <button class="hot-anime-retry" @click="getBannerList">重试</button>
        </div>

        <div v-else-if="bannerList.length === 0" class="banner-state">
          暂无推荐番剧
        </div>

        <template v-else>
           <el-carousel
          :interval="5000"
          arrow="never"
          :height="bannerHeight"
          trigger="click"
          @change="handleSlideChange"
          :autoplay="false"
          ref="carouselRef"
      >
        <el-carousel-item v-for="(item, index) in bannerList" :key="index">
          <div class="banner-content">
            <img :src="item.coverImage" :alt="item.title" class="banner-image">
          </div>
        </el-carousel-item>
      </el-carousel>

      <!-- 底部缩略图 -->
      <div class="thumbnail-list">
        <div
            v-for="(item, index) in bannerList"
            :key="index"
            class="thumbnail-item"
            :class="{ 'active': currentIndex === index }"
            @mouseenter="handleThumbnailHover(index)"
        >
          <img :src="item.coverImage" :alt="item.title">
          <div class="thumbnail-title">{{ item.title }}</div>
          <div
              v-if="currentIndex === index"
              class="progress-bar"
              :style="{ width: `${progress}%` }"
          ></div>
        </div>
      </div>
        </template>
      
    </div>

    <!-- 番剧热播榜 -->
    <div class="hot-anime-section">
      <div class="section-header">
        <div class="title">
          <img class="title-icon" src="../assets/imge/huohua.png" alt="hot">
          番剧热播榜
        </div>
        <div class="more">
          查看全部 <i class="el-icon-arrow-right"></i>
        </div>
      </div>

        <div class="hot-anime-list">
        <div v-if="hotAnimeLoading" class="hot-anime-state">
            正在加载番剧热播榜...
        </div>

        <div v-else-if="hotAnimeError" class="hot-anime-state">
            <span>热播榜加载失败</span>
            <button class="hot-anime-retry" @click="getHotAnimeList">
            重试
            </button>
        </div>

        <div v-else-if="hotAnimeList.length === 0" class="hot-anime-state">
            暂无热播番剧
        </div>

       <div
  v-else
  v-for="(anime, index) in hotAnimeList"
  :key="anime.id"
  class="hot-anime-item"
>
  <div class="anime-cover">
    <img
      :src="anime.images?.large || anime.images?.common"
      :alt="anime.name_cn || anime.name"
    >
    <div class="score">{{ anime.rating?.score ?? '暂无评分' }}</div>
  </div>

  <div class="anime-info">
    <div class="rank-number">{{ anime.rating?.rank || index + 1 }}</div>
    <div class="info-content">
      <div class="title">{{ anime.name_cn || anime.name }}</div>
      <div class="desc">{{ anime.summary || '暂无简介' }}</div>
    </div>
  </div>
</div>
        </div>
            </div>

            <!-- 新番时间表 -->
            <div class="schedule-section">
            <div class="section-header">
                <div class="title">
                <img class="title-icon" src="../assets/imge/naozhong.png" alt="schedule">
                新番时间表
                </div>
                <div class="more">
                查看全部 <i class="el-icon-arrow-right"></i>
                </div>
            </div>

      <div class="schedule-content">
        <div class="weekday-tabs">
          <div v-for="(day, index) in weekdays"
               :key="index"
               :class="['weekday-tab', { active: currentDay === day.id }]"
               @click="currentDay = day.id"
          >
            {{ day.cn }}
          </div>
        </div>

        <div class="schedule-scroll-wrapper" ref="scrollWrapper" @mousedown="startDrag" @mousemove="onDrag"
             @mouseup="stopDrag" @mouseleave="stopDrag">
          <div class="anime-schedule-list">
           <div v-if="scheduleLoading" class="no-data">
              正在加载新番时间表...
            </div>

            <div v-else-if="scheduleError" class="no-data">
              <span>新番时间表加载失败</span>
              <button class="hot-anime-retry" @click="getScheduleList">重试</button>
            </div>

            <div v-else-if="scheduleList.length === 0" class="no-data">
              当天暂无更新
            </div>

                                        <div
                        v-else
                        v-for="(anime, index) in scheduleList"
                        :key="index"
                        class="schedule-item"
                      >

              <!-- Bangumi 日历提供播出日期，不包含具体时刻 -->
      <div class="time">{{ anime.air_date || '日期待定' }}</div>
              <div class="schedule-cover">
                <!-- 图片缺失或加载失败时，显示下方的占位层 -->
                <div class="schedule-cover-placeholder">暂无封面</div>

                <!-- 只有接口提供图片地址时才加载图片 -->
                <img
                  v-if="anime.images"
                  :src="anime.images"
                  :alt="anime.title"
                  @error="event => { event.target.style.display = 'none' }"
                >

                <div class="score" v-if="anime.score">{{ anime.score }}</div>
              </div>
              <div class="schedule-info">
                <div class="title">{{ anime.title }}</div>
                <!-- Bangumi 的 eps 表示总集数，不代表当前更新进度 -->
                <div class="episode">
                  {{ anime.eps ? `共${anime.eps}集` : '总集数待定' }}
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import {ref, onUnmounted, onMounted, computed} from 'vue'

// 导入学习版的番剧轮播和分页接口
import { getAnimeCarousel } from '../api/anime.js'
// 导入原项目使用的热门番剧和更新时间表接口
import { getHotAnime, getAnimeSchedule } from '../api/bangumi.js'

const activeTab = ref('recommended')
const currentIndex = ref(0)
const carouselRef = ref(null)
const progress = ref(0)
let progressTimer = null


// 轮播图数据
const bannerList = ref([])

// 记录轮播数据的加载和失败状态
const bannerLoading = ref(true)
const bannerError = ref(false)

// 热播榜数据
const hotAnimeList = ref([])
const hotAnimeLoading = ref(true)
const hotAnimeError = ref(false)
// 计算轮播图高度
const bannerHeight = ref('520px')

// 更新轮播图高度
const updateBannerHeight = () => {
    const width = window.innerWidth
  // 番剧横幅接近 3:1，按图片比例计算高度，避免宽屏下横幅过高
  const height = Math.floor(width / 3)
  const finalHeight = Math.max(180, Math.min(height, 600))
  bannerHeight.value = `${finalHeight}px`
}



// 监听窗口大小变化
const handleResize = () => {
  updateBannerHeight()
}

// 处理轮播图切换，并重新开始当前图片的计时
const handleSlideChange = (index) => {
  currentIndex.value = index
  resetProgress()
}

// 鼠标悬停时切换到对应图片
const handleThumbnailHover = (index) => {
  if (index === currentIndex.value) {
    resetProgress()
    return
  }

  clearInterval(progressTimer)
  progress.value = 0
  carouselRef.value?.setActiveItem(index)
}

// 重置进度条，并在 5 秒后切换下一张
const resetProgress = () => {
  clearInterval(progressTimer)
  progress.value = 0

  // 没有多张图片时不启动自动切换
  if (bannerList.value.length <= 1) return

  progressTimer = setInterval(() => {
    progress.value += 2

    if (progress.value >= 100) {
      clearInterval(progressTimer)
      progressTimer = null

      const nextIndex = (currentIndex.value + 1) % bannerList.value.length
      carouselRef.value?.setActiveItem(nextIndex)
    }
  }, 100)
}

// 组件挂载时更新轮播图高度
onMounted(() => {
  updateBannerHeight()
  window.addEventListener('resize', handleResize)
})

// 组件卸载时清理计时器和窗口监听
onUnmounted(() => {
  clearInterval(progressTimer)
  window.removeEventListener('resize', handleResize)
})
//获取轮播图内容
// 获取轮播图内容
// 获取轮播图内容，并记录加载结果
const getBannerList = async () => {
  bannerLoading.value = true
  bannerError.value = false

  try {
    const response = await getAnimeCarousel()
    bannerList.value = Array.isArray(response.data.data)
      ? response.data.data
      : []

    // 数据返回后再启动轮播计时
    resetProgress()
  } catch (error) {
    console.error('获取番剧轮播失败:', error)
    bannerList.value = []
    bannerError.value = true
  } finally {
    bannerLoading.value = false
  }
}
getBannerList()



// 获取热播榜数据，并记录加载或失败状态
const getHotAnimeList = async () => {
  hotAnimeLoading.value = true
  hotAnimeError.value = false

  try {
    const response = await getHotAnime()
    const list = response.data?.data
    hotAnimeList.value = Array.isArray(list) ? list : []
  } catch (error) {
    console.error('获取番剧热播榜失败:', error)
    hotAnimeList.value = []
    hotAnimeError.value = true
  } finally {
    hotAnimeLoading.value = false
  }
}
getHotAnimeList()

// 新番时间表数据
const weekdays = [
  { id: 1, en: 'Mon', cn: '周一' },
  { id: 2, en: 'Tue', cn: '周二' },
  { id: 3, en: 'Wed', cn: '周三' },
  { id: 4, en: 'Thu', cn: '周四' },
  { id: 5, en: 'Fri', cn: '周五' },
  { id: 6, en: 'Sat', cn: '周六' },
  { id: 7, en: 'Sun', cn: '周日' }
]
const currentDay = ref(1) // 默认显示周一
const allScheduleList = ref([])

// 记录新番时间表的加载和失败状态
const scheduleLoading = ref(true)
const scheduleError = ref(false)



// 计算当前显示的列表
const scheduleList = computed(() => {
  // 获取当前选中日期的数据
  const currentDayData = allScheduleList.value?.[currentDay.value - 1] || {}
  const items = currentDayData.items || []

  return items.map(item => ({
    ...item,
    // 格式化时间
    // 格式化评分
    score: item.rating?.score ? Number(item.rating.score).toFixed(1) : null,
    // 使用中文名优先
    title: item.name_cn || item.name || '',
    // 图片地址
    images: item.images?.large || ''
  }))
})

// 获取新番时间表数据
const getScheduleList = async () => {
  scheduleLoading.value = true
  scheduleError.value = false

  try {
    const res = await getAnimeSchedule()
    if (res && Array.isArray(res.data)) {
      allScheduleList.value = res.data
    } else {
      allScheduleList.value = []
    }
  } catch (error) {
    console.error('获取新番时间表失败:', error)
    allScheduleList.value = []
    scheduleError.value = true
  } finally {
    scheduleLoading.value = false
  }
}

onMounted(() => {
  getScheduleList()
})

// 拖动相关状态
const scrollWrapper = ref(null)
const isDragging = ref(false)
const startX = ref(0)
const scrollLeft = ref(0)
const lastX = ref(0)

// 开始拖动
const startDrag = (e) => {
  isDragging.value = true
  startX.value = e.pageX
  lastX.value = e.pageX
  scrollLeft.value = scrollWrapper.value.scrollLeft
}

// 拖动中
const onDrag = (e) => {
  if (!isDragging.value) return
  e.preventDefault()

  const deltaX = e.pageX - lastX.value
  scrollWrapper.value.scrollLeft -= deltaX
  lastX.value = e.pageX
}

// 停止拖动
const stopDrag = () => {
  isDragging.value = false


}

</script>

<style scoped>

.anime-cover {
  height: 250px;
  background-color: #f5f5f5;
  margin-bottom: 8px;
}

.anime-title {
  font-size: 14px;
  margin-bottom: 8px;
}

.anime-info {
  font-size: 12px;
  color: #999;
  display: flex;
  justify-content: space-between;
}

/* 轮播图区域样式 */
.banner-section {
  width: 100%;
  position: relative;
  margin-top: -64px;
  overflow: visible;
}

.el-carousel {
  width: 100%;
  overflow: hidden;
  position: relative;
}

.banner-image {
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center;
}

.banner-content {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: visible;
}

/* 修改底部渐变遮罩 */
.banner-content::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 300px; /* 增加渐变高度 */
  background: linear-gradient(
    to bottom,
    transparent 0%,
    rgba(245, 247, 250, 0.2) 40%,
    rgba(245, 247, 250, 0.6) 70%,
    rgba(245, 247, 250, 0.98) 100%
  );
  pointer-events: none;
  z-index: 1;
}

/* 底部缩略图样式 */
.thumbnail-list {
  display: flex;
  justify-content: center;
  gap: 15px;
  margin-top: min(-100px, -10%); /* 增加上移距离 */
  padding: 0 20px;
  position: relative;
  z-index: 2;
  padding-top: 64px; /* 添加顶部内边距，为导航栏留出空间 */
}

.thumbnail-item {
  width: 200px;
  cursor: pointer;
  transition: all 0.3s ease;
  position: relative;
  border-radius: 8px;
  overflow: hidden;
  transform-origin: center bottom;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
  border: 2px solid rgba(255, 255, 255, 0.9);
  border-top-width: 0;
  backdrop-filter: blur(4px);
}

.thumbnail-item img {
  width: 100%;
  height: 112px;
  object-fit: cover;
  border-radius: 4px;
  transition: all 0.3s ease;
}

.thumbnail-item::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 20px;
  background: linear-gradient(
      to bottom,
      rgba(0, 0, 0, 0.3),
      transparent
  );
  z-index: 2;
}

.progress-bar {
  position: absolute;
  top: -3px;
  left: -3px;
  right: -3px;
  height: 4px;
  background: linear-gradient(
      to right,
      rgba(255, 255, 255, 0.95),
      rgba(255, 255, 255, 0.8)
  );
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.2);
  transition: width 0.1s ease-out;
  z-index: 3;
}

.thumbnail-item.active {
  transform: translateY(-10px) scale(1.2);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.15);
  z-index: 2;
  border-color: #fff;
  border-top-width: 0;

  &::before {
    background: linear-gradient(
        to bottom,
        rgba(0, 0, 0, 0.4),
        transparent
    );
  }

  .progress-bar {
    height: 8px;
    background: linear-gradient(
        to right,
        rgba(255, 255, 255, 1),
        rgba(255, 255, 255, 0.9)
    );
    box-shadow: 0 2px 6px rgba(0, 0, 0, 0.3);
  }

  .thumbnail-title {
    font-weight: 500;
  }
}

.thumbnail-item:not(.active) {
  filter: brightness(0.8);
  transform: scale(0.95);
  border-color: rgba(255, 255, 255, 0.6);
  border-top-width: 0;

  &::before {
    opacity: 0.8;
  }

  .progress-bar {
    opacity: 0.9;
    background: linear-gradient(
        to right,
        rgba(255, 255, 255, 0.8),
        rgba(255, 255, 255, 0.6)
    );
  }
}

.thumbnail-item:hover:not(.active) {
  border-color: rgba(255, 255, 255, 0.9);
  border-top-width: 0;

  &::before {
    opacity: 0.9;
  }

  .progress-bar {
    opacity: 1;
    background: linear-gradient(
        to right,
        rgba(255, 255, 255, 0.9),
        rgba(255, 255, 255, 0.7)
    );
  }
}

.thumbnail-title {
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  padding: 8px;
  font-size: 14px;
  color: #fff;
  background: linear-gradient(
      to bottom,
      transparent,
      rgba(0, 0, 0, 0.5) 30%,
      rgba(0, 0, 0, 0.8)
  );
  text-align: center;
  text-shadow: 0 1px 2px rgba(0, 0, 0, 0.5);
  transition: all 0.3s ease;
  border-bottom-left-radius: 6px;
  border-bottom-right-radius: 6px;
  z-index: 2;
}

/* 响应式调整 */
@media screen and (max-width: 1200px) {
  .thumbnail-item {
    width: 180px;
  }

  .thumbnail-item img {
    height: 100px;
  }
}

@media screen and (max-width: 768px) {
  .thumbnail-item {
    width: 160px;
  }

  .thumbnail-item img {
    height: 80px;
  }

  .thumbnail-title {
    font-size: 12px;
    padding: 6px;
  }

  .banner-content::after {
    height: 250px;
  }
  
  .thumbnail-list {
    margin-top: min(-80px, -9%);
    gap: 10px;
  }
}

/* 番剧热播榜样式 */
.hot-anime-section {
  width: 100%;
  max-width: 1800px;
  margin: 0 auto;
  padding: 20px 40px;
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.section-header .title {
  font-size: 24px;
  font-weight: bold;
  display: flex;
  align-items: center;
  gap: 8px;
  color: #333;
}

.section-header .more {
  color: #666;
  cursor: pointer;
  transition: color 0.3s ease;
  font-size: 14px;
}

.section-header .more:hover {
  color: #ff6b6b;
}

.hot-anime-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 20px;
}

/* 热播榜请求期间或无数据时显示状态 */
.hot-anime-state {
  grid-column: 1 / -1;
  min-height: 140px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: #888;
}

/* 请求失败时保留可重试入口 */
.hot-anime-retry {
  padding: 6px 12px;
  border: 1px solid #ddd;
  border-radius: 4px;
  background: #fff;
  color: #555;
  cursor: pointer;
}

.hot-anime-retry:hover {
  border-color: #ff6b6b;
  color: #ff6b6b;
}

.hot-anime-item {
  position: relative;
  border-radius: 8px;
  overflow: hidden;
  transition: all 0.3s ease;
  background: #fff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  width: 100%;
}

.rank-number {
  font-size: 28px;
  font-weight: 600;
  color: #ff6b6b;
  line-height: 1;
  z-index: 1;
  min-width: 32px;
  text-align: center;
}

.info-content {
  flex: 1;
  min-width: 0;
}

.anime-cover {
  position: relative;
  overflow: hidden;
  border-radius: 8px 8px 0 0;
  aspect-ratio: 3/4;
  width: 100%;
}

.anime-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.3s ease;
}

.score {
  position: absolute;
  bottom: 8px;
  right: 8px;
  color: #fff;
  font-size: 24px;
  font-weight: bold;
  text-shadow: 0 2px 4px rgba(0, 0, 0, 0.5);
}

.anime-info {
  padding: 16px;
  background: #fff;
  display: flex;
  gap: 12px;
  align-items: flex-start;
}

.anime-info .title {
  font-size: 16px;
  font-weight: 500;
  color: #333;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  line-height: 1.4;
  margin-bottom: 4px;
}

.anime-info .desc {
  font-size: 14px;
  color: #999;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  line-height: 1.4;
}

.hot-anime-item:hover {
  transform: translateY(-4px);
  box-shadow: 0 8px 20px rgba(0, 0, 0, 0.1);
}

.hot-anime-item:hover img {
  transform: scale(1.05);
}

/* 前三名特殊样式 */
.hot-anime-item:nth-child(1) .rank-number {
  font-size: 28px;
  color: #ff6b6b;
}

.hot-anime-item:nth-child(2) .rank-number {
  color: #047edf;
}

.hot-anime-item:nth-child(3) .rank-number {
  color: #7c4dff;
}

/* 加图片遮罩 */
.anime-cover::after {
  content: '';
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  height: 50%;
  background: linear-gradient(
      to bottom,
      transparent,
      rgba(0, 0, 0, 0.4)
  );
  pointer-events: none;
}

.title-icon {
  width: 30px;
  height: 30px;
  object-fit: contain;
  vertical-align: middle;
}

@media screen and (max-width: 1600px) {
  .hot-anime-section {
    padding: 20px;
  }
}

@media screen and (max-width: 768px) {
  .hot-anime-list {
    grid-template-columns: repeat(auto-fill, minmax(160px, 1fr));
  }
}

/* 新番时间表样式 */
.schedule-section {
  width: 100%;
  max-width: 1800px;
  margin: 30px auto 0;
  padding: 20px 40px;
}

.weekday-tabs {
  display: flex;
  gap: 12px;
  margin-bottom: 20px;
  border-bottom: 1px solid #e5e5e5;
  padding-bottom: 10px;
  padding-left: 10px;
}

.weekday-tab {
  padding: 6px 20px;
  cursor: pointer;
  font-size: 16px;
  color: #666;
  border-radius: 20px;
  transition: all 0.3s ease;
  min-width: 80px;
  text-align: center;
  position: relative;
}

.weekday-tab.active {
  background: #1890ff;
  color: #fff;
  font-weight: 500;
}

.weekday-tab:hover:not(.active) {
  background: rgba(24, 144, 255, 0.1);
  color: #1890ff;
}

.weekday-tab.active::after {
  content: '';
  position: absolute;
  bottom: -10px;
  left: 50%;
  transform: translateX(-50%);
  width: 24px;
  height: 3px;
  background: #1890ff;
  border-radius: 2px;
}

.schedule-content {
  position: relative;
}

.schedule-scroll-wrapper {
  overflow-x: auto;
  scrollbar-width: none;
  -ms-overflow-style: none;
  padding: 10px 0;
  cursor: grab;
  user-select: none;
}

.schedule-scroll-wrapper::-webkit-scrollbar {
  display: none;
}

.schedule-scroll-wrapper:active {
  cursor: grabbing;
}

.schedule-scroll-wrapper * {
  user-select: none;
  -webkit-user-drag: none;
}

.anime-schedule-list {
  display: flex;
  gap: 20px;
  position: relative;
  padding-top: 20px;
  will-change: transform;
}

.anime-schedule-list::before {
  content: '';
  position: absolute;
  top: 10px;
  left: 0;
  right: 0;
  height: 2px;
  background: #f0f0f0;
  z-index: 1;
}

.schedule-item {
  width: 200px;
  flex-shrink: 0;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  transition: all 0.3s ease;
  overflow: hidden;
  position: relative;
  height: 340px; /* 固定高度 */
}

.time {
  position: absolute;
  top: 8px;
  left: 8px;
  z-index: 2;
  padding: 4px 8px;
  border-radius: 4px;
  background: rgba(0, 0, 0, 0.65);
  color: #fff;
  font-size: 12px;
  line-height: 1.4;
  white-space: nowrap;
}

.schedule-cover {
  width: 100%;
  height: 280px;
  border-radius: 4px;
  overflow: hidden;
  position: relative;
}

/* 封面缺失时显示的背景占位层 */
.schedule-cover-placeholder {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #999;
  background: #f2f3f5;
  z-index: 0;
}

.schedule-cover img {
  position: relative;
  z-index: 1;
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.3s ease;
}
.schedule-item:hover img {
  transform: scale(1.05);
}

.schedule-cover .score {
  position: absolute;
  bottom: 8px;
  right: 8px;
  color: #fff;
  font-size: 24px;
  font-weight: bold;
  text-shadow: 0 2px 4px rgba(0, 0, 0, 0.5);
  z-index: 2;
}

.schedule-info {
  padding: 12px;
  background: #fff;
  border-top: 1px solid #f5f5f5;
  height: 60px; /* 固定信息区域高度 */
}

.schedule-info .title {
  font-size: 14px;
  font-weight: 500;
  color: #333;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  line-height: 1.4;
}

.schedule-info .episode {
  font-size: 12px;
  color: #999;
  margin-top: 4px;
}

@media screen and (max-width: 1600px) {
  .schedule-section {
    padding: 20px;
  }

  .anime-schedule-list {
    grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  }
}

@media screen and (max-width: 768px) {
  /* 手机端保留横向滑动列表，不使用 grid 布局 */
  .anime-schedule-list {
    gap: 12px;
  }

  /* 把日期、封面和信息排在同一行 */
  .schedule-item {
    display: flex;
    align-items: center;
    gap: 10px;
    width: 200px;
    height: 100px;
    padding: 10px;
    box-sizing: border-box;
  }

  /* 缩小封面，并避免在横向卡片中被压扁 */
  .schedule-cover {
    width: 70px;
    height: 70px;
    flex: 0 0 70px;
  }

  /* 让标题使用封面右侧剩余空间 */
  .schedule-info {
    flex: 1;
    min-width: 0;
    height: auto;
    padding: 0;
    border-top: 0;
  }

  /* 小封面上的评分同步缩小 */
  .schedule-cover .score {
    right: 4px;
    bottom: 4px;
    font-size: 16px;
  }

  /* 手机端卡片较矮，隐藏桌面时间轴横线 */
  .anime-schedule-list::before {
    display: none;
  }
}

/* 确保图片和文字不会影响拖动 */
.schedule-item * {
  pointer-events: none;
}

/* 允许容���本身接收鼠标事件 */
.schedule-scroll-wrapper,
.anime-schedule-list,
.schedule-item {
  pointer-events: auto;
}

.no-data {
  width: 100%;
  text-align: center;
  padding: 40px 0;
  color: #999;
  font-size: 14px;
}

.schedule-info .title {
  font-size: 14px;
  font-weight: 500;
  color: #333;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  line-height: 1.4;
  max-width: 100%;
}

/* 统一评分遮罩效果 */
.anime-cover::after,
.schedule-cover::after {
  content: '';
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  height: 50%;
  background: linear-gradient(
    to bottom,
    transparent,
    rgba(0, 0, 0, 0.4)
  );
  pointer-events: none;
}


/* 轮播接口等待或没有数据时使用的占位区域 */
.banner-state {
  min-height: 240px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: #888;
}
</style>