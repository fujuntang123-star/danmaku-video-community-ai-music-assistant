// 导入会自动附加登录令牌的统一请求实例
import request from '../utils/request.js'

// 调用后端登录接口
export const userLogin = (loginData) => {
  // 创建表单参数，匹配后端接收的 account 和 password
  const params = new URLSearchParams()

  // 添加登录账号
  params.append('account', loginData.account)

  // 添加登录密码
  params.append('password', loginData.password)

  // 发送表单格式的登录请求
  return request.post('/user/login', params)
}

// 请求后端发送注册邮箱验证码
export const sendRegisterEmailCode = (email) => {
  // 将邮箱作为查询参数发送
  return request.post('/email', null, {
    params: {
      email
    }
  })
}

// 调用后端注册接口
export const userRegister = (registerData) => {
  // 创建表单参数，匹配后端接收的用户字段
  const params = new URLSearchParams()

  // 添加用户名字段，后端注册服务会生成正式用户名
  params.append('username', registerData.username || '')

  // 添加注册邮箱
  params.append('email', registerData.email)

  // 添加邮箱验证码
  params.append('code', registerData.code)

  // 添加密码；确认密码只用于前端校验，不发送给后端
  params.append('password', registerData.password)

  // 发送表单格式的注册请求
  return request.post('/user/register', params)

  
}

// 获取当前登录用户资料
export const getCurrentUserInfo = () => {
  // 统一请求实例会自动附带当前登录令牌
  return request.get('/user/userInfo')
}


// 查询当前登录用户是否关注了指定用户
export const getUserFollow = (userId) => {
  // 请求指定 UP 主的关注关系
  return request.get(`/user/follow/${userId}`)
}

// 关注或取消关注指定用户
export const setUserFollow = (userId, isFollow) => {
  // 将关注状态作为查询参数发送给后端
  return request.put(`/user/follow/${userId}`, null, {
    params: {
      isFollow
    }
  })
}

// 根据用户名获取对应的 UP 主主页信息
export const getUserHomeInfo = (username) => {
  return request.get('/user/homeList', {
    params: { username }
  })
}

// 请求后端发送找回密码用的邮箱验证码
export const sendResetEmailCode = (email) => {
  return request.post('/email/forget', null, {
    params: { email }
  })
}

// 将邮箱、验证码和新密码提交给后端
export const resetPassword = (resetData) => {
  const params = new URLSearchParams()
  params.append('email', resetData.email)
  params.append('code', resetData.code)
  params.append('password', resetData.password)

  return request.post('/user/resetPassword', params)
}

// 更新当前登录用户的个人资料
export const updateUserInfo = (data) => {
  // 后端使用 @RequestBody 接收，因此直接发送 JSON 对象
  return request.put('/user/updateUser', data)
}


// 通知后端注销当前登录令牌
export const logout = () => {
  return request.delete('/user/logout')
}