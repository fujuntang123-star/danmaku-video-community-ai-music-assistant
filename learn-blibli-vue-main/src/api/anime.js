// 复用统一请求实例访问后端
import request from '../utils/request.js'


// 获取后端配置的番剧轮播列表
export const getAnimeCarousel = () => {
  return request.get('/Carousel')
}

// 分页获取番剧列表
export const getAnimeList = ({ pageNum = 1, pageSize = 20 } = {}) => {
  return request.get('/anime', {
    params: {
      pageNum,
      pageSize
    }
  })
}

// 根据番剧 id 获取番剧详情和剧集列表
export const getAnimeDetail = (animeId) => {
  return request.get(`/anime/episode/${animeId}`)
}

// 创建番剧：将番剧资料作为 JSON 请求体提交给后端
// 登录令牌由 request 的请求拦截器自动添加
export const addAnime = (data) => {
  return request.post('/anime', data)
}

// 修改指定番剧的资料
// animeId 放在路径中，修改后的字段放在 JSON 请求体中
export const updateAnime = (animeId, data) => {
  return request.put(`/anime/${animeId}`, data)
}

// 上传剧集视频
// config 用来传入上传进度回调，以及取消请求的 signal
// FormData 的 Content-Type 和 boundary 交给浏览器处理
export const uploadAnimeVideo = (formData, config = {}) => {
  return request.post('/file/uploadVideo', formData, config)
}

// 为指定番剧添加剧集
export const addAnimeEpisode = (animeId, data) => {
  return request.post(`/anime/episode/${animeId}`, data)
}

// 删除指定编号的整部番剧
export const deleteAnime = (animeId) => {
  return request.delete(`/anime/${animeId}`)
}

// 更新指定番剧中的一集
export const updateAnimeEpisode = (animeId, episodeId, data) => {
  return request.put(
    `/anime/episode/${animeId}/${episodeId}`,
    data
  )
}

// 删除指定番剧中的一集
export const deleteAnimeEpisode = (animeId, episodeId) => {
  return request.delete(`/anime/episode/${animeId}/${episodeId}`)
}