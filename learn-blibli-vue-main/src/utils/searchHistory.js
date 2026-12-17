// 本地存储中搜索历史使用的键名
const HISTORY_KEY = 'search_history'

// 最多保留最近搜索的 10 个关键词
const MAX_HISTORY = 10

// 读取已保存的搜索历史
export const getSearchHistory = () => {
  try {
    const history = JSON.parse(localStorage.getItem(HISTORY_KEY) || '[]')

    // 只接受数组格式，避免无效数据影响后续操作
    return Array.isArray(history) ? history : []
  } catch {
    // 本地数据格式错误时返回空列表
    return []
  }
}

// 保存关键词，并将最近搜索的词放到列表最前面
export const addSearchHistory = (keyword) => {
  const normalizedKeyword = String(keyword || '').trim()

  // 忽略空关键词
  if (!normalizedKeyword) {
    return
  }

  const history = getSearchHistory()

  // 删除旧记录中的同名关键词，避免重复
  const updatedHistory = history.filter(item => item !== normalizedKeyword)

  // 将本次关键词放到最前面，并限制历史记录数量
  updatedHistory.unshift(normalizedKeyword)
  const limitedHistory = updatedHistory.slice(0, MAX_HISTORY)

  // 将更新后的历史记录保存到浏览器本地存储
  localStorage.setItem(HISTORY_KEY, JSON.stringify(limitedHistory))

  return limitedHistory
}

// 清除所有搜索历史
export const clearSearchHistory = () => {
  localStorage.removeItem(HISTORY_KEY)
}