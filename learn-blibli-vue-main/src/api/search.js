// 复用统一请求实例，按项目现有方式发送 API 请求
import request from '../utils/request.js'

// 根据关键词和分页参数搜索视频
export const searchVideos = ({ keyword, pageNum = 1, pageSize = 20 }) => {
  return request.get('/search', {
    params: {
      keyword,
      pageNum,
      pageSize
    }
  })
}

// 根据用户名或昵称搜索用户
export const searchUsers = ({ keyword, pageNum = 1, pageSize = 20 }) => {
  return request.get('/search/user', {
    params: {
      keyword,
      pageNum,
      pageSize
    }
  })
}

// 根据番剧标题搜索番剧
export const searchAnime = ({ keyword, pageNum = 1, pageSize = 20 }) => {
  return request.get('/search/anime', {
    params: {
      keyword,
      pageNum,
      pageSize
    }
  })
}