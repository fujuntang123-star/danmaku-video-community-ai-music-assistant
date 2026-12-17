<template>
 <section class="hero">
  <el-carousel
  :height="carouselHeight"
  :interval="4000"
  indicator-position="none"
>
    <el-carousel-item
      v-for="item in carouselItems"
      :key="item.id"
    >
      <div class="carousel-slide">
        <!-- 轮播图底部的标题、简介和观看入口 -->
        <div class="carousel-mask">
          <h2>{{ item.title }}</h2>
          <p>{{ item.description }}</p>

          <!-- 对应原项目的观看按钮区域 -->
          <div class="carousel-info">
            <span class="play-icon">
              <el-icon><VideoPlay /></el-icon>
              立即观看
            </span>
          </div>
        </div>
      </div>
    </el-carousel-item>
  </el-carousel>
</section>

 <main class="home-page">
  <!-- 标题和图标对应原项目的热门推荐区域 -->
<h2 class="section-title">
  <el-icon><VideoPlay /></el-icon>
  热门推荐
</h2>
    <p v-if="loading">正在加载视频...</p>
    <p v-else-if="errorMessage">{{ errorMessage }}</p>
    <!-- 空状态：请求成功、没有报错，但后端返回的视频列表为空时显示 -->
    <p v-else-if="videos.length === 0">暂无视频</p>
    <div v-else class="video-grid">
  <article
    v-for="video in videos"
    :key="video.id"
    class="video-card"
    @click="selectVideo(video)"
  >
   <!-- 显示视频封面和标题 -->
<!-- 固定封面区域的比例，避免不同图片尺寸影响卡片布局 -->
<div class="video-thumbnail">
  <img class="cover-image" :src="video.cover" :alt="video.title">
</div>
<h3>{{ video.title }}</h3>

<!-- 显示接口返回的 UP 主头像和昵称 -->
<div class="video-info">
  <span class="uploader">
    <el-avatar :size="24" :src="video.userPic">
      {{ video.nickname ? video.nickname.slice(0, 1) : 'U' }}
    </el-avatar>
    <span>{{ video.nickname || '未知UP主' }}</span>
  </span>
</div>
  </article>
</div>

</main>
<!-- 首页右下角的刷新和返回顶部按钮 -->
<div class="fixed-buttons">
  <!-- 点击后重新加载视频列表 -->
  <button
  class="action-button"
  type="button"
  aria-label="刷新视频列表"
  @click="handleRefresh"
>
  <el-icon><Refresh /></el-icon>
</button>

  <!-- 页面滚动超过 400px 后显示返回顶部按钮 -->
  <el-backtop
    :right="40"
    :bottom="40"
    :visibility-height="400"
    class="back-to-top"
    aria-label="返回顶部"
  >
    <el-icon><ArrowUp /></el-icon>
  </el-backtop>
</div>
</template>


<script setup>
import { ref, onMounted, onUnmounted } from 'vue'
import { getVideoList } from '../api/video.js'
import { useRouter } from 'vue-router'
// 用于显示热门推荐标题前的播放图标
// 导入热门推荐、刷新和返回顶部所需的图标
import { VideoPlay, Refresh, ArrowUp } from '@element-plus/icons-vue'
// 首页轮播图数据，每个对象代表一张轮播图

// 首页轮播图数据
const carouselItems = [
  {
    id: 1,
    title: '我推的孩子',
    description: '16岁的天才少女星野爱久爱海梦想成为偶像，但在甄选会上却屡屡受挫……'
  },
  {
    id: 2,
    title: '败犬女主太多了',
    description: '这是一段视频介绍文字，简单描述视频的主要内容……'
  },
  {
    id: 3,
    title: '青之箱',
    description: '这是另一段视频介绍文字，帮助用户了解视频内容……'
  },
  {
    id: 4,
    title: '缘结甘神家',
    description: '在新的相遇中，展开一段温暖有趣的故事。'
  }
]
// 当前轮播图的高度
const carouselHeight = ref('800px')

// 根据窗口宽度调整轮播图高度
// 根据窗口尺寸调整轮播图高度，避免它占满首屏
const updateCarouselHeight = () => {
  // 获取当前窗口的宽度和可视高度
  const width = window.innerWidth
  const viewportHeight = window.innerHeight
  let height

  // 手机端根据屏幕宽度计算高度，并限制在可视高度的 42% 以内
  if (width <= 768) {
    height = Math.min(width * 0.62, viewportHeight * 0.42)
  } else {
    // 电脑端使用可视高度的 60%，并把最高高度限制为 560px
    height = Math.min(viewportHeight * 0.6, 560)
  }

  // 确保轮播图不会矮于 220px
  height = Math.max(height, 220)

  // 把计算后的数字转换为带 px 单位的字符串，供 el-carousel 使用
  carouselHeight.value = `${Math.round(height)}px`
}
    const router = useRouter() // 用于编程式跳转

// 点击卡片时跳转到详情页，携带该视频的 id

    const loading = ref(false)
    const errorMessage = ref('')
    const videos = ref([])

    

    // 点击卡片后，使用视频 id 打开对应的详情页
    const selectVideo = (video) => {
    router.push({
        name: 'video-detail',
        params: { id: video.id } // 把视频 id 传给 /video/:id
    })
    }
    const loadVideos = async () => {
    loading.value = true
    errorMessage.value = ''
    try {
        const result = await getVideoList()
        videos.value = result.data.data
    } catch {
        errorMessage.value = '视频加载失败，请稍后重试'
    } finally {
        loading.value = false
    }
    }
    // 点击刷新按钮时，按原项目的行为重新加载整个页面
const handleRefresh = () => {
  window.location.reload()
}
   onMounted(() => {
  updateCarouselHeight()
  window.addEventListener('resize', updateCarouselHeight)
  loadVideos()
})

onUnmounted(() => {
  window.removeEventListener('resize', updateCarouselHeight)
})
</script>



<style scoped>
/* 让首页内容区域横向铺开，接近原项目的布局 */
.home-page {
  width: 100%;
  max-width: none;
  box-sizing: border-box;
  margin: 0 auto;
  padding: 32px 40px;
}

/* 窄屏下逐步缩小左右留白 */
@media (max-width: 1200px) {
  .home-page {
    padding-right: 20px;
    padding-left: 20px;
  }
}

@media (max-width: 900px) {
  .home-page {
    padding-right: 16px;
    padding-left: 16px;
  }
}

@media (max-width: 600px) {
  .home-page {
    padding-right: 12px;
    padding-left: 12px;
  }
}

/* 横向排列标题文字和播放图标 */
.section-title {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  margin: 0 0 24px;
  color: #18191c;
  font-size: 24px;
  font-weight: 700;
}

/* 使用原项目的粉色强调图标 */
.section-title .el-icon {
  color: #fb7299;
}







/* 宽屏显示 8 列，较窄屏幕再逐步减少列数 */
.video-grid {
  display: grid;
  grid-template-columns: repeat(8, minmax(0, 1fr));
  gap: 20px;
}

/* 桌面屏幕显示 6 列 */
@media (max-width: 2000px) {
  .video-grid {
    grid-template-columns: repeat(6, minmax(0, 1fr));
  }
}

/* 中等宽度屏幕显示 5 列 */
@media (max-width: 1600px) {
  .video-grid {
    grid-template-columns: repeat(5, minmax(0, 1fr));
  }
}

/* 较窄屏幕显示 4 列 */
@media (max-width: 1400px) {
  .video-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}

/* 平板横屏显示 3 列 */
@media (max-width: 1200px) {
  .video-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 16px;
  }
}

/* 平板竖屏显示 2 列 */
@media (max-width: 900px) {
  .video-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

/* 手机屏幕显示 1 列 */
@media (max-width: 600px) {
  .video-grid {
    grid-template-columns: 1fr;
    gap: 12px;
  }
}



.hero {
  width: 100%;

  /* 抵消 App.vue 的顶部留白，让轮播图延伸到透明导航后面 */
  margin-top: -64px;
}

.carousel-slide {
  position: relative;
  height: 100%;
  background: linear-gradient(125deg, #172c4d, #412e5b);
}

/* 轮播图底部的渐变遮罩层 */
.carousel-mask {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  padding: 32px;
  color: white;
  background: linear-gradient(transparent, #000b);
}

/* 单独设置轮播图标题，覆盖全局 h2 样式 */
.carousel-mask h2 {
  margin: 0 0 8px;
  color: #fff;
  font-size: 32px;
  font-weight: 700;
}

/* 单独设置轮播图说明文字 */
.carousel-mask p {
  margin: 0;
  color: rgba(255, 255, 255, 0.9);
  font-size: 16px;
  font-weight: 400;
  line-height: 1.6;
}

/* 横向排列 UP 主头像和昵称 */
.video-info {
  display: flex;
  align-items: center;
  margin-top: 12px;
  color: #666;
  font-size: 13px;
}

/* 让头像与昵称之间留出间距 */
.uploader {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
/* 保持封面为 16:9，并裁切超出容器的部分 */
.video-thumbnail {
  width: 100%;
  aspect-ratio: 16 / 9;
  margin-bottom: 8px;
  overflow: hidden;
  border-radius: 4px;
  background: #f5f5f5;
}

/* 让图片填满封面区域 */
.cover-image {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.3s ease;
}

/* 悬停时轻微放大图片，放大部分由封面容器裁切 */
.video-thumbnail:hover .cover-image {
  transform: scale(1.05);
}

/* 使用紧凑内边距和圆角，让卡片接近原项目样式 */
.video-card {
  min-width: 0;
  margin-bottom: 15px;
  padding: 8px;
  overflow: hidden;
  border-radius: 6px;
  background: white;
  box-shadow: 0 1px 4px #00000012;
  cursor: pointer;
  transition: transform 0.3s ease, box-shadow 0.3s ease;
}

/* 标题最多显示两行，避免长标题撑高卡片 */
.video-card h3 {
  display: -webkit-box;
  margin: 4px 0;
  overflow: hidden;
  color: #18191c;
  font-size: 15px;
  font-weight: 500;
  line-height: 1.4;
  text-overflow: ellipsis;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

/* 鼠标悬停时轻微抬起卡片 */
.video-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.1);
}
/* 将两个按钮固定在页面右下角并垂直排列 */
.fixed-buttons {
  position: fixed;
  right: 40px;
  bottom: 40px;
  z-index: 999;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

/* 统一刷新按钮和返回顶部按钮的尺寸与颜色 */
.action-button,
:deep(.back-to-top) {
  position: static;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  padding: 0;
  border: 0;
  border-radius: 8px;
  color: #fff;
  background: #fb7299;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.1);
  cursor: pointer;
}

/* 窄屏下缩小按钮并靠近屏幕边缘 */
@media (max-width: 768px) {
  .fixed-buttons {
    right: 16px;
    bottom: 20px;
    gap: 10px;
  }

  .action-button,
  :deep(.back-to-top) {
    width: 40px;
    height: 40px;
  }
}
/* 设置按钮图标尺寸和颜色 */
.action-button .el-icon,
:deep(.back-to-top .el-icon) {
  color: #fff;
  font-size: 20px;
}
/* 横向排列观看入口，并与上方简介保持间距 */
.carousel-info {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-top: 16px;
}

/* 原项目的粉色观看按钮，图标与文字横向排列 */
.play-icon {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 20px;
  border-radius: 4px;
  color: #fff;
  background-color: #fb7299;
  font-size: 16px;
  cursor: pointer;
  transition: background-color 0.3s ease,
              transform 0.3s ease,
              box-shadow 0.3s ease;
}

/* 鼠标悬停时变亮、上移并显示阴影 */
.play-icon:hover {
  background-color: #fc8bab;
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgba(251, 114, 153, 0.4);
}
</style>

