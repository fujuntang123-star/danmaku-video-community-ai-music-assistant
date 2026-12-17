// 使用统一请求实例，自动携带当前用户的登录令牌
import request from '../utils/request.js'

// 分页查询当前用户发布的视频
export const getUserVideos = (params) => {
  // params 包含 pageNum 和 pageSize，作为 URL 查询参数发送
  return request.get('/user/video', { params })
}

// 发布视频，后端通过 JSON 接收视频资料
export const publishVideo = (videoData) => {
  return request.post('/user/video', videoData)
}


// 修改视频，需要在 JSON 数据中包含视频 id
export const updateVideo = (videoData) => {
  return request.put('/user/video', videoData)
}

// 删除视频，后端通过查询参数接收 id
export const deleteVideo = (id) => {
  return request.delete('/user/video', {
    params: { id }
  })
}


// 查询当前用户对视频的互动状态
// action 使用原项目的 like（点赞）或 favorite（收藏）
export const getVideoInteraction = (videoId, action) => {
  return request.get(`/user/video/${videoId}/doAction`, {
    params: { action }
  })
}

// 切换互动状态：已点赞则取消，未点赞则添加
export const toggleVideoInteraction = (videoId, action) => {
  return request.put(`/user/video/${videoId}/doAction`, null, {
    params: { action }
  })
}

// 为视频投一枚币；后端会阻止同一用户重复投币
export const coinVideo = (videoId) => {
  return request.post(`/user/video/${videoId}/coin`)
}

// 清理当前登录用户上传、但尚未被数据库内容引用的临时文件
export const cleanupPendingUpload = (url) => {
  return request.delete('/file/pending', {
    params: { url }
  })
}
