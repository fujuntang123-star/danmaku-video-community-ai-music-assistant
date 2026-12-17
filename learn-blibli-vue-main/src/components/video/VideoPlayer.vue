<template>
  <!-- ArtPlayer 播放器容器，鼠标移动时显示返回按钮 -->
  <div
    ref="playerContainer"
    class="player-shell"
    @mousemove="showBackButton = true"
    @mouseleave="showBackButton = false"
  >
    <button
      class="back-button"
      :class="{ 'is-visible': showBackButton }"
      type="button"
      aria-label="返回上一页"
      @click="router.back()"
    >
      <el-icon><ArrowLeft /></el-icon>
    </button>

    <!-- ArtPlayer 会在这个容器中创建播放器 -->
    <div class="artplayer-app"></div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowLeft } from '@element-plus/icons-vue'
import Artplayer from 'artplayer'
import artplayerPluginDanmuku from 'artplayer-plugin-danmuku'
import { ElMessage } from 'element-plus'
import { getBarrageList, sendBarrage } from '../../api/barrage.js'

// 接收播放页传入的视频信息
const props = defineProps({
      // 接收播放页传入的宽屏状态
  isCollapsed: { type: Boolean, default: false },
  videoUrl: { type: String, required: true },
  poster: { type: String, default: '' },
  title: { type: String, default: '' },
  videoId: { type: [String, Number], required: true }
  
})

// 将播放器全屏状态通知给播放页
const emit = defineEmits(['toggle-collapse'])

const router = useRouter()
const playerContainer = ref(null)
const art = ref(null)
const showBackButton = ref(false)

// 创建 ArtPlayer，并接入当前视频的弹幕
const initPlayer = () => {
  if (art.value || !props.videoUrl || !playerContainer.value) {
    return
  }

  const container = playerContainer.value.querySelector('.artplayer-app')
  if (!container) {
    return
  }

  art.value = new Artplayer({
    container,
    url: props.videoUrl,
    poster: props.poster,
    title: props.title,
    volume: 0.5,
    autoplay: false,
    pip: true,
    autoSize: true,
    autoMini: true,
    screenshot: true,
    setting: true,
    loop: false,
    flip: true,
    rotate: true,
    playbackRate: true,
    aspectRatio: true,
    fullscreen: true,
    fullscreenWeb: true,
    subtitleOffset: true,
    miniProgressBar: true,
    mutex: true,
    backdrop: true,
    playsInline: true,
    autoPlayback: true,
    airplay: true,
    theme: '#00a1d6',
    lang: 'zh-cn',


        // 原项目的画中画和宽屏按钮
    controls: [
      {
        position: 'right',
        html: '画中画',
        click: function () {
          art.value.pip = !art.value.pip
        },
      },
      {
        position: 'right',
        html: `<div class="wide-screen-btn" title="宽屏模式">
          <svg class="wide-screen-icon" viewBox="0 0 1024 1024" version="1.1" xmlns="http://www.w3.org/2000/svg" width="200" height="200">
            <path d="M824.448 199.552H199.552c-49.30133333 0-89.26933333 39.968-89.26933333 89.26933333v446.35733334c0 49.30133333 39.968 89.26933333 89.26933333 89.26933333h624.896c49.30133333 0 89.26933333-39.968 89.26933333-89.26933333V288.82133333c0-49.30133333-39.95733333-89.26933333-89.26933333-89.26933333zM338.98666667 521.32266667l45.90933333 45.90933333c13.07733333 13.06666667 13.07733333 34.272 0 47.33866667-13.07733333 13.07733333-34.272 13.07733333-47.33866667 0l-55.232-55.232-31.616-31.616c-8.68266667-8.68266667-8.68266667-22.76266667 0-31.44533334l31.616-31.616 55.232-55.232c13.07733333-13.06666667 34.272-13.06666667 47.33866667 0 13.07733333 13.07733333 13.07733333 34.272 0 47.33866667l-45.90933333 45.90933333c-5.152 5.152-5.152 13.49333333 0 18.64533334z m417.45066666 6.4l-31.62666666 31.616-55.232 55.232c-13.07733333 13.07733333-34.272 13.07733333-47.33866667 0-13.06666667-13.06666667-13.06666667-34.272 0-47.33866667l45.90933333-45.90933333c5.14133333-5.152 5.14133333-13.49333333 0-18.64533334l-45.90933333-45.90933333c-13.06666667-13.07733333-13.06666667-34.272 0-47.33866667 13.07733333-13.06666667 34.272-13.06666667 47.33866667 0l55.232 55.232 31.62666666 31.616c8.68266667 8.68266667 8.68266667 22.76266667 0 31.44533334z" />
          </svg>
        </div>`,
        tooltip: '宽屏模式',
        click: function () {
          // 通知播放页切换宽屏布局
          emit('toggle-collapse', !props.isCollapsed)
        },
      },
    ],

        // 允许跨域读取视频资源
    moreVideoAttr: {
      crossOrigin: 'anonymous'
    },

    // 添加原项目中的画质设置菜单
    settings: [
      {
        width: 200,
        html: '画质',
        selector: [
          {
            html: '自动',
            default: true,
            url: props.videoUrl
          }
        ]
      }
    ],

    // 配置当前可用的视频清晰度
    quality: [
      {
        default: true,
        html: '自动',
        url: props.videoUrl
      }
    ],

    // 配置播放进度预览图
    thumbnails: {
      url: props.poster,
      number: 60,
      column: 10
    },

    // 使用原项目的弹幕插件，读取后端返回的弹幕
    plugins: [
      artplayerPluginDanmuku({
        danmuku: async () => {
          try {
            const response = await getBarrageList(props.videoId)
            const list = response.data?.data ?? []

            // 转换为弹幕插件需要的数据格式
            return Array.isArray(list)
              ? list.map(item => ({
                  text: item.text,
                  time: item.time,
                  color: item.color || '#ffffff',
                  type: item.type || 0,
                  border: false
                }))
              : []
          } catch (error) {
            console.error('获取弹幕失败:', error)
            return []
          }
        },

        speed: 5,
        opacity: 1,
        fontSize: 25,
        color: '#ffffff',
        mode: 0,
        margin: [10, '25%'],
        antiOverlap: true,
        useWorker: true,
        synchronousPlayback: false,
        maxLength: 100,
    // 播放器宽度小于 900px 时，将弹幕输入栏移到控制栏下方
        width: 900,
        minWidth: 200,
        maxWidth: 400,
        theme: 'dark',
        
        // 开始输入弹幕时暂停视频，方便用户输入
        onInput: () => {
          if (art.value && !art.value.paused) {
            art.value.pause()
          }
        },

        // 弹幕成功发送后恢复播放
        onSend: () => {
          if (art.value && art.value.paused) {
            art.value.play()
          }
        },
        // 将弹幕内容和当前播放时间提交到后端
        beforeEmit: async (danmu) => {
          try {
            const response = await sendBarrage({
              videoId: Number(props.videoId),
              text: danmu.text,
              time: art.value.currentTime,
              color: danmu.color
            })

            if (response.data?.code === 200) {
              ElMessage.success('发送弹幕成功')
              return true
            }

            ElMessage.error(response.data?.message || '发送弹幕失败')
            return false
                    } catch (error) {
            // 记录详细错误，方便在浏览器控制台排查
            console.error('发送弹幕失败:', error)

            // 根据失败类型显示对应提示
            if (error.response?.status === 401) {
              ElMessage.error('请先登录后再发送弹幕')
            } else if (error.response) {
              // 请求已到达服务器，但服务器处理失败
              ElMessage.error('服务器处理弹幕失败，请稍后重试')
            } else {
              // 没有收到服务器响应，通常是网络连接问题
              ElMessage.error('网络连接失败，请检查网络后重试')
            }

            return false
          }
        }
      })
    ]
  })

  // 全屏时通知父组件调整播放页布局
  art.value.on('fullscreen', (state) => {
    emit('toggle-collapse', state)
  })

  art.value.on('fullscreenWeb', (state) => {
    document.body.style.overflow = state ? 'hidden' : ''
    emit('toggle-collapse', state)
  })

  art.value.on('error', (error) => {
    console.error('视频播放错误:', error)
    ElMessage.error('视频加载失败，请稍后重试')
  })
}

// 视频信息加载后初始化播放器；切换视频时更新播放器资源
watch(
  () => props.videoUrl,
  async (videoUrl) => {
    if (!videoUrl) {
      return
    }

    await nextTick()

    if (!art.value) {
      initPlayer()
      return
    }

    art.value.url = videoUrl
    art.value.poster = props.poster
    art.value.title = props.title
  },
  { immediate: true }
)

// 确保播放器容器挂载后完成初始化
onMounted(() => {
  nextTick(initPlayer)
})

// 离开播放页时销毁播放器并恢复页面滚动
onBeforeUnmount(() => {
  if (art.value) {
    art.value.destroy()
    art.value = null
  }

  document.body.style.overflow = ''
})
</script>

<style scoped>
/* 播放器固定为 16:9，并让 ArtPlayer 填满容器 */
.player-shell {
  position: relative;
  width: 100%;
  aspect-ratio: 16 / 9;
  overflow: hidden;
  border-radius: 8px 8px 0 0;
  background: #000;
}

.artplayer-app {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}

:deep(.art-video-player) {
  width: 100% !important;
  height: 100% !important;
}

/* 返回按钮默认隐藏，鼠标移入播放器时显示 */
.back-button {
  position: absolute;
  top: 16px;
  left: 16px;
  z-index: 10;
  display: flex;
  width: 36px;
  height: 36px;
  align-items: center;
  justify-content: center;
  border: 0;
  border-radius: 50%;
  color: #fff;
  background: rgb(0 0 0 / 55%);
  cursor: pointer;
  opacity: 0;
  visibility: hidden;
}

.back-button.is-visible {
  opacity: 1;
  visibility: visible;
}

/* 网页全屏会把播放器移动到 body，因此这些样式需要全局匹配 */
:global(.art-video-player .wide-screen-btn) {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0 8px;
  cursor: pointer;
  transition: all 0.2s;
}

:global(.art-video-player .wide-screen-icon) {
  width: 28px;
  height: 28px;
  fill: currentColor;
  transition: all 0.2s;
}

:global(.art-video-player .wide-screen-btn:hover) {
  opacity: 0.85;
}

:global(.art-video-player .wide-screen-btn:hover .wide-screen-icon) {
  transform: scale(1.1);
}

/* 网页全屏和普通布局下，都让右侧控件组离边缘远一点 */
:global(.art-video-player .art-controls-right) {
  margin-right: 15px !important;
}
</style>