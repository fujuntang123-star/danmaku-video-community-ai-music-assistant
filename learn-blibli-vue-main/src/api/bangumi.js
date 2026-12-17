// 请求原项目使用的外部番剧数据接口
import axios from 'axios'




// 从 Bangumi 获取按排名排序的动画条目，10 秒无响应则报错
export const getHotAnime = () => {
  return axios.get('https://api.bgm.tv/v0/subjects', {
    params: {
      type: 2,
      sort: 'rank',
      limit: 25
    },
    timeout: 10000
  })
}

// 从 Bangumi 获取每周番剧时间表，10 秒无响应则报错
export const getAnimeSchedule = () => {
  return axios.get('https://api.bgm.tv/calendar', {
    timeout: 10000
  })
}