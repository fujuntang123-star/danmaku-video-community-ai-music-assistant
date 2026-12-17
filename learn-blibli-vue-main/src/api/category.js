// 复用统一请求实例，自动携带当前用户的登录令牌
import request from '../utils/request.js'

// 获取当前登录用户的分类列表
export const getCategories = () => {
  return request.get('/category')
}

// 新增分类
export const addCategory = (data) => {
  return request.post('/category', data)
}