// 导入 Pinia 状态定义方法
import { defineStore } from 'pinia'

// 导入 Vue 响应式数据方法
import { ref } from 'vue'

// 创建当前用户资料状态
export const useUserInfoStore = defineStore('userInfo', () => {
  // 保存当前登录用户资料
  const info = ref({})

  // 更新用户资料
  const setInfo = (newInfo) => {
    info.value = newInfo
  }

  // 清除用户资料
  const removeInfo = () => {
    info.value = {}
  }

  // 暴露用户资料和更新方法
  return {
    info,
    setInfo,
    removeInfo
  }
})