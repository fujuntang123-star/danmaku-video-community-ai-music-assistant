<template>
  <main class="anime-detail">
    <button class="back-button" type="button" @click="router.back()">
      返回
    </button>

    <p v-if="loading">正在加载番剧信息...</p>
    <p v-else-if="errorMessage">{{ errorMessage }}</p>

    <template v-else>
      <section class="anime-info">
        <img
          class="anime-cover"
          :src="anime.coverImage"
          :alt="anime.title"
        >
        <div>
          <h1>{{ anime.title }}</h1>
          <p>状态：{{ anime.status || '未知' }}</p>
          <p>首播日期：{{ anime.releaseDate || '未知' }}</p>
          <p>{{ anime.description || '暂无简介' }}</p>
        </div>
      </section>

<section class="episodes">
  <h2>剧集列表（{{ anime.episodes.length }}）</h2>

  <p v-if="anime.episodes.length === 0">暂无剧集</p>

  <div v-if="currentEpisode" class="episode-player">
    <div class="player-heading">
      <h3>
        第 {{ currentEpisode.episodeNumber }} 集：{{ currentEpisode.episodeTitle }}
      </h3>
      <button
        type="button"
        class="close-player"
        @click="currentEpisode = null"
      >
        关闭播放器
      </button>
    </div>

    <video
      :key="currentEpisode.episodeVideo"
      :src="currentEpisode.episodeVideo"
      :poster="currentEpisode.episodeImage || anime.coverImage"
      controls
      playsinline
      preload="metadata"
      @error="handleEpisodeVideoError"
    />

    <p v-if="videoErrorMessage" class="video-error" role="alert">
      {{ videoErrorMessage }}
    </p>
  </div>

  <button
    v-for="episode in anime.episodes"
    :key="episode.episodeId"
    type="button"
    class="episode-item"
    :class="{ 'is-active': currentEpisode?.episodeId === episode.episodeId }"
    :disabled="!episode.episodeVideo"
    @click="playEpisode(episode)"
  >
    <img
      v-if="episode.episodeImage"
      :src="episode.episodeImage"
      :alt="episode.episodeTitle || '剧集封面'"
    >
    <div class="episode-copy">
      <h3>第 {{ episode.episodeNumber }} 集：{{ episode.episodeTitle }}</h3>
      <p>时长：{{ episode.duration ?? '未知' }} 分钟</p>
      <p>发布时间：{{ formatDate(episode.airDate) }}</p>
      <p>{{ episode.episodeVideo ? '点击播放' : '暂无可播放视频' }}</p>
    </div>
  </button>
</section>
    </template>
  </main>
</template>

<script setup>
// 导入页面数据和路由监听功能
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
// 导入番剧详情接口
import { getAnimeDetail } from '../api/anime.js'

const route = useRoute()
const router = useRouter()

// 保存番剧资料和页面请求状态
const anime = ref({
  episodes: []
})
const loading = ref(false)
const errorMessage = ref('')
const currentEpisode = ref(null)
const videoErrorMessage = ref('')

// 点击剧集后切换播放器中的视频
const playEpisode = (episode) => {
  if (!episode.episodeVideo) return

  currentEpisode.value = episode
  videoErrorMessage.value = ''
}

// 视频地址失效或格式无法播放时显示提示
const handleEpisodeVideoError = () => {
  videoErrorMessage.value = '视频加载失败，请检查视频地址或格式'
}

// 格式化剧集发布时间
const formatDate = (dateValue) => {
  if (!dateValue) return '未知'
  return new Date(dateValue).toLocaleDateString('zh-CN')
}

const loadAnimeDetail = async (animeId) => {
  loading.value = true
  errorMessage.value = ''
  currentEpisode.value = null
  videoErrorMessage.value = ''
  try {
    const response = await getAnimeDetail(animeId)

    // 学习版请求实例返回 Axios 响应，后端数据位于 response.data.data
    anime.value = response.data.data || { episodes: [] }
    anime.value.episodes ||= []
  } catch (error) {
    console.error('加载番剧详情失败:', error)
    errorMessage.value = '番剧信息加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

// 进入页面或切换番剧 id 时重新请求详情
watch(
  () => route.params.id,
  (animeId) => {
    if (animeId) loadAnimeDetail(animeId)
  },
  { immediate: true }
)
</script>

<style scoped>
.anime-detail {
  max-width: 1100px;
  min-height: calc(100vh - 64px);
  margin: 0 auto;
  padding: 24px;
  color: #18191c;
}

.back-button {
  margin-bottom: 20px;
  padding: 8px 14px;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  background: #fff;
  cursor: pointer;
}

.anime-info {
  display: flex;
  gap: 20px;
  padding: 20px 0;
  border-bottom: 1px solid #e3e5e7;
}

.episode-item {
  display: flex;
  align-items: flex-start;
  width: 100%;
  gap: 20px;
  padding: 20px 12px;
  border: 0;
  border-bottom: 1px solid #e3e5e7;
  color: inherit;
  background: transparent;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.episode-item:not(:disabled):hover {
  background: #f6f7f8;
}

.episode-item.is-active {
  background: #fff2f6;
}

.episode-item:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

.episode-copy {
  flex: 1;
  min-width: 0;
}

.episode-player {
  margin: 20px 0;
  padding: 16px;
  background: #f6f7f8;
}

.player-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}

.player-heading h3 {
  margin: 0;
}

.episode-player video {
  display: block;
  width: 100%;
  aspect-ratio: 16 / 9;
  background: #000;
  object-fit: contain;
}

.close-player {
  flex: 0 0 auto;
  padding: 6px 10px;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  background: #fff;
  cursor: pointer;
}

.video-error {
  color: #d03050;
}

.anime-cover {
  width: 220px;
  aspect-ratio: 3 / 4;
  flex: 0 0 auto;
  object-fit: cover;
}

.episodes {
  margin-top: 28px;
}

.episode-item img {
  width: 160px;
  aspect-ratio: 16 / 9;
  flex: 0 0 auto;
  object-fit: cover;
}

.episode-item h3 {
  margin-top: 0;
}

@media (max-width: 600px) {
  .anime-detail {
    padding: 16px;
  }

  .anime-info,
  .episode-item {
    gap: 12px;
  }

  .anime-cover {
    width: 120px;
  }

  .episode-item img {
    width: 110px;
  }
}
</style>