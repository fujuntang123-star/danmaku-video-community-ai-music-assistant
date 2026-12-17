import axios from 'axios'

const request = axios.create({
  baseURL: '/api'
})



export const getVideoList = () => {
  return request.get('/video')
}

// 根据 id 获取单个视频详情，id 会拼接到 URL 末尾
// 根据后端详情接口，通过 id 查询单个视频
export const getVideoDetail = (id) => {
  return request.get('/video/videoInfo', {
    params: { id } // Axios 会把 id 放进 URL 查询参数
  })
}

