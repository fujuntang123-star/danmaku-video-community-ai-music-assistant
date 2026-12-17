import axios from 'axios'

// 通过 Vite 的 /music-api 代理访问 8082 歌曲服务。
const request = axios.create({
  baseURL: '/music-api'
})

// 根据歌曲 ID 查询详情。
export const getSongDetail = (audioId) => {
  const id = Number(audioId)

  if (!Number.isInteger(id) || id <= 0) {
    return Promise.reject(new Error('歌曲 ID 必须是正整数'))
  }

  return request.get(`/music/songs/${id}`)
}

// 根据歌曲 ID 生成本地音乐后端的音频流地址。
export const getSongAudioUrl = (audioId) => {
  const id = Number(audioId)

  // 拒绝无效 ID，避免页面生成错误的音频请求地址。
  if (!Number.isInteger(id) || id <= 0) {
    return ''
  }

  // /music-api 由 Vite 代理到 8082；文件路径不会暴露给浏览器。
  // 后端音频接口支持 Range 请求，供播放器分段加载和拖动进度。
  return `/music-api/music/songs/${id}/audio`
}