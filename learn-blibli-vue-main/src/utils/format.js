// 按原项目的规则，将发布时间转换为相对时间
export const formatDate = (value) => {
  // 时间缺失或无效时，不显示错误日期
  if (!value) return ''

  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''

  // 计算发布时间距离现在经过了多少毫秒
  const diff = Date.now() - date.getTime()

  // 较早的日期统一显示为 YYYY-MM-DD
  const fullDate = () => {
    const year = date.getFullYear()
    const month = String(date.getMonth() + 1).padStart(2, '0')
    const day = String(date.getDate()).padStart(2, '0')

    return `${year}-${month}-${day}`
  }

  // 如果数据中的时间晚于当前时间，直接显示日期
  // 避免出现“-1分钟前”这样的文字
  if (diff < 0) return fullDate()

  const minutes = Math.floor(diff / 60000)

  // 不足一分钟
  if (minutes < 1) return '刚刚'

  // 不足一小时
  if (minutes < 60) return `${minutes}分钟前`

  const hours = Math.floor(diff / 3600000)

  // 不足24小时
  if (hours < 24) return `${hours}小时前`

  const days = Math.floor(diff / 86400000)

  // 不足七天
  if (days < 7) return `${days}天前`

  return fullDate()
}