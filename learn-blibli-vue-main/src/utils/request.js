// 导入 Axios，用来创建统一的 HTTP 请求实例
import axios from 'axios'

// 导入登录令牌状态
import { useTokenStore } from '../stores/token.js'

// 清理过期账号资料，并通知顶部导航打开登录框
import { useUserInfoStore } from '../stores/userInfo.js'
import eventBus from './eventBus.js'
// 创建所有 API 共用的请求实例
const request = axios.create({
  baseURL: '/api'
})

// 发送请求前，将已保存的令牌加入请求头
request.interceptors.request.use(
  (config) => {
    // 读取当前登录状态中的令牌
    const tokenStore = useTokenStore()

    // 有令牌时，按后端要求设置 Authorization 请求头
    if (tokenStore.token) {
      config.headers.Authorization = tokenStore.token
    }

    // 返回修改后的请求配置
    return config
  },
  (error) => {
    // 请求配置出错时，将错误继续传给调用处
    return Promise.reject(error)
  }
)

// 导出统一请求实例，供各个 API 文件复用

// 保留完整 Axios 响应，让现有 response.data 读取方式继续有效
request.interceptors.response.use(
  (response) => response,
  (error) => {
    // 只处理 HTTP 401，业务响应里的 code 不在这里判断
    if (error.response?.status === 401) {
      const tokenStore = useTokenStore()

      // 请求头保存的是发出请求时使用的令牌
      const failedToken = error.config?.headers?.Authorization

      // 旧账号的请求失败时，不能清除后来登录的新账号
      // 多个请求同时失效时，也只会触发一次登录弹窗
      if (failedToken && failedToken === tokenStore.token) {
        tokenStore.removeToken()
        useUserInfoStore().removeInfo()
        eventBus.emit('showLogin')
      }
    }

    // 继续交给调用处处理失败，不能把错误当成成功返回
    return Promise.reject(error)
  }
)

export default request