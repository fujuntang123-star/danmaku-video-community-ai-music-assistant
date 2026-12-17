// 导入 Pinia 的状态定义方法
import { defineStore } from 'pinia'

// 导入 Vue 响应式数据方法
import { ref } from 'vue'

// 创建登录令牌状态
export const useTokenStore = defineStore('token', () => {
  // 从本地存储读取已有令牌
  const token = ref(localStorage.getItem('token') || '')

  // 保存登录令牌
  const setToken = (newToken) => {
    token.value = newToken
    localStorage.setItem('token', newToken)
  }

  // 清除登录令牌
  const removeToken = () => {
    token.value = ''
    localStorage.removeItem('token')
  }

  // 暴露状态和操作方法
  return {
    token,
    setToken,
    removeToken
  }
})