// 导入会自动附加登录令牌的统一请求实例
import request from '../utils/request.js'

// 根据视频 id 获取评论列表
export const getComments = (videoId) => {
  return request.get('/comments', {
    params: {
      id: videoId
    }
  })
}

// 发布一条评论
export const addComment = (videoId, content) => {
  return request.post('/comments/publish', {
    id: videoId,
    content
  })
}

// 回复指定视频下面的一条评论
export const addReply = (videoId, parentId, content) => {
  return request.post('/comments/reply', {
    videoId,
    parentId,
    content
  })
}