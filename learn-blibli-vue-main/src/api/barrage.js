// 复用统一请求实例，以便弹幕请求自动携带登录令牌
import request from '../utils/request.js'

// 根据视频 id 获取弹幕列表
export const getBarrageList = (videoId) => {
  return request.get('/user/barrage/get', {
    params: { videoId }
  })
}

// 发送弹幕
export const sendBarrage = (barrageData) => {
  return request.post('/user/barrage/send', barrageData)
}