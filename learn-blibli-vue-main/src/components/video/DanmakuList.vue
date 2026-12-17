<template>
  <div class="danmaku-list-container">
    <!-- 弹幕列表标题栏，点击后展开或收起 -->
    <div class="danmaku-header" @click="toggleExpand">
      <div class="header-left">
        <el-icon class="list-icon">
          <ChatDotRound />
        </el-icon>
        <span class="title">弹幕列表</span>
      </div>

      <!-- 根据展开状态旋转箭头图标 -->
      <el-icon
        class="expand-icon"
        :class="{ 'is-expanded': isExpanded }"
      >
        <ArrowDown />
      </el-icon>
    </div>

    <!-- 只有展开后才显示弹幕内容 -->
    <div v-show="isExpanded" class="danmaku-content">
      <div v-loading="loading" class="danmaku-items">
       <!-- 加载失败时显示原因，避免误显示“暂无弹幕” -->
<div v-if="danmakuError" class="empty-state">
  <span>{{ danmakuError }}</span>
  <span>收起后重新展开可重试</span>
</div>

<!-- 有弹幕时循环显示弹幕 -->
<template v-else-if="danmakuList.length > 0">
          <div
            v-for="item in danmakuList"
            :key="item.id"
            class="danmaku-item"
          >
            <div class="danmaku-info">
              <!-- 显示弹幕出现的时间 -->
              <span class="time">{{ formatTime(item.time) }}</span>

              <!-- 显示弹幕文字，并使用弹幕自己的颜色 -->
              <span
                class="content"
                :style="{ color: getTextColor(item.color) }"
              >
                {{ item.text }}
              </span>
            </div>
          </div>
        </template>

        <!-- 没有弹幕时显示空状态 -->
        <div v-else class="empty-state">
          <el-icon class="empty-icon">
            <ChatLineSquare />
          </el-icon>
          <span>暂无弹幕</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref, watch } from 'vue'
import {
  ArrowDown,
  ChatDotRound,
  ChatLineSquare
} from '@element-plus/icons-vue'
import { getBarrageList } from '../../api/barrage.js'

// 接收父组件传入的视频 id
const props = defineProps({
  videoId: {
    type: [String, Number],
    required: true
  }
})

// 保存弹幕列表是否展开
const isExpanded = ref(false)

// 保存弹幕请求状态
const loading = ref(false)

// 保存当前视频的弹幕数据
const danmakuList = ref([])

// 记录弹幕是否已经请求过，避免重复请求
const isDataLoaded = ref(false)

// 单独保存失败原因，避免把请求失败显示成没有弹幕
const danmakuError = ref('')

// 点击标题栏时切换展开状态
const toggleExpand = () => {
  isExpanded.value = !isExpanded.value

  // 第一次展开时才请求弹幕数据
  if (isExpanded.value && !isDataLoaded.value) {
    loadDanmakuList()
  }
}

// 请求当前视频的弹幕列表
const loadDanmakuList = async () => {
  loading.value = true
  danmakuError.value = ''
  isDataLoaded.value = false

  try {
    const response = await getBarrageList(props.videoId)
    const result = response.data

    // HTTP 成功后，还要检查后端的业务状态
    if (result?.code !== 200) {
      throw new Error(result?.message || '弹幕加载失败')
    }

    // 成功的空数组表示没有弹幕；其他格式不能冒充成功
    if (!Array.isArray(result.data)) {
      throw new Error('弹幕列表数据格式不正确')
    }

    danmakuList.value = result.data
    isDataLoaded.value = true
  } catch (error) {
    console.error('获取弹幕列表失败:', error)

    // 失败不缓存为“已加载”，重新展开面板时仍能重试
    danmakuList.value = []
    isDataLoaded.value = false

    // 在面板中区分加载失败与真正没有弹幕
    if (error.response?.status === 401) {
      danmakuError.value = '登录状态已失效，请重新登录'
    } else if (error.response?.status === 429) {
      danmakuError.value = '请求过于频繁，请稍后重试'
    } else {
      danmakuError.value =
        error.response?.data?.message ||
        error.message ||
        '弹幕加载失败，请稍后重试'
    }
  } finally {
    loading.value = false
  }
}

// 把秒数转换为 00:00 格式
const formatTime = (seconds) => {
  const totalSeconds = Number(seconds) || 0
  const minutes = Math.floor(totalSeconds / 60)
  const remainingSeconds = Math.floor(totalSeconds % 60)

  return `${String(minutes).padStart(2, '0')}:${String(remainingSeconds).padStart(2, '0')}`
}

// 白色弹幕放在浅色背景上时改成深色，保证可读性
const getTextColor = (color) => {
  if (!color) {
    return '#18191c'
  }

  const normalizedColor = String(color).toLowerCase()

  if (
    normalizedColor === '#fff' ||
    normalizedColor === '#ffffff' ||
    normalizedColor === 'white' ||
    normalizedColor === 'rgb(255,255,255)' ||
    normalizedColor === 'rgb(255, 255, 255)'
  ) {
    return '#18191c'
  }

  return color
}

// 组件挂载后加载一次弹幕数据
onMounted(() => {
  loadDanmakuList()
})

// 视频 id 变化时清空旧数据，并重新请求新视频的弹幕
watch(
  () => props.videoId,
  (newVideoId) => {
    if (!newVideoId) {
      return
    }

    isDataLoaded.value = false
    danmakuList.value = []
    // 新视频不继续显示上一条视频的错误
    danmakuError.value = ''

    if (isExpanded.value) {
      loadDanmakuList()
    }
  }
)
</script>

<style scoped>
/* 弹幕列表整体容器 */
.danmaku-list-container {
  margin-top: 16px;
  overflow: hidden;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

/* 弹幕列表标题栏 */
.danmaku-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid #f1f2f3;
  cursor: pointer;
}

/* 鼠标悬停时突出标题栏 */
.danmaku-header:hover {
  background: #f5f7fa;
}

/* 标题左侧图标和文字 */
.header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.list-icon {
  color: #00aeec;
  font-size: 18px;
}

.title {
  color: #18191c;
  font-size: 16px;
  font-weight: 500;
}

/* 展开箭头 */
.expand-icon {
  color: #9499a0;
  transition: transform 0.3s;
}

/* 展开后旋转箭头 */
.expand-icon.is-expanded {
  transform: rotate(180deg);
}

/* 弹幕内容区域 */
.danmaku-content {
  max-height: 300px;
  padding: 12px;
  overflow-y: auto;
  background: #fbfbfb;
}

/* 弹幕列表最小高度 */
.danmaku-items {
  min-height: 100px;
}

/* 单条弹幕 */
.danmaku-item {
  margin-bottom: 1px;
  padding: 8px;
  background: #fff;
}

/* 偶数行使用轻微不同的背景色 */
.danmaku-item:nth-child(even) {
  background: #fafafa;
}

/* 鼠标悬停时突出当前弹幕 */
.danmaku-item:hover {
  background: #f6f7f8;
}

/* 弹幕时间和文字横向排列 */
.danmaku-info {
  display: flex;
  align-items: center;
  gap: 12px;
}

/* 弹幕出现时间 */
.time {
  min-width: 45px;
  color: #9499a0;
  font-size: 13px;
}

/* 弹幕文字 */
.content {
  word-break: break-all;
  color: #18191c;
  font-size: 14px;
  font-weight: 500;
  transition: opacity 0.2s;
}

/* 鼠标悬停时稍微降低透明度 */
.content:hover {
  opacity: 0.8;
}

/* 没有弹幕时的空状态 */
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 32px 0;
  color: #9499a0;
  background: #fff;
}

.empty-icon {
  margin-bottom: 8px;
  font-size: 32px;
}

.empty-state span {
  font-size: 14px;
}
</style>