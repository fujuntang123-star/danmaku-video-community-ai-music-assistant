<template>
  <!-- 登录弹窗 -->
  <el-dialog
    :model-value="props.visible && !showResetPassword"
    width="760px"
    :show-close="false"
    class="login-dialog"
    :close-on-click-modal="false"
    @close="handleLoginDialogClose"
  >
    <!-- 弹窗顶部标签和关闭按钮 -->
    <div class="dialog-header">
      <div class="dialog-tabs">
        <!-- 登录标签 -->
        <button
          class="tab-item"
          :class="{ active: currentView === 'login' }"
          type="button"
          @click="switchView('login')"
        >
          登录
        </button>

        <!-- 注册标签暂时保留，下一步接入注册逻辑 -->
       <button
        class="tab-item"
        :class="{ active: currentView === 'register' }"
        type="button"
        @click="switchView('register')"
      >
        注册
      </button>
      </div>

      <!-- 关闭按钮 -->
      <button
        class="close-button"
        type="button"
        @click="closeDialog"
      >
        <el-icon>
          <Close />
        </el-icon>
      </button>
    </div>

    <!-- 登录弹窗主体 -->
    <div class="dialog-content">
      <div class="login-image" aria-hidden="true"></div>

      <!-- 右侧登录区域 -->
      <div class="login-panel">
        <!-- 登录页面 -->
        <div v-if="currentView === 'login'" class="login-form">
          <h2>登录哔哩哔哩</h2>
          <p class="login-subtitle">登录后享受更多精彩内容</p>

          <el-form
            :model="loginForm"
            @submit.prevent="handleLogin"
          >
            <!-- 账号输入框 -->
            <el-form-item>
              <el-input
                v-model="loginForm.account"
                size="large"
                placeholder="请输入账号或邮箱"
                autocomplete="username"
              >
                <template #prefix>
                  <el-icon>
                    <User />
                  </el-icon>
                </template>
              </el-input>
            </el-form-item>

            <!-- 密码输入框 -->
            <el-form-item>
              <el-input
                v-model="loginForm.password"
                size="large"
                type="password"
                show-password
                placeholder="请输入密码"
                autocomplete="current-password"
                @keyup.enter="handleLogin"
              >
                <template #prefix>
                  <el-icon>
                    <Lock />
                  </el-icon>
                </template>
              </el-input>
            </el-form-item>

            <!-- 记住登录和忘记密码 -->
            <div class="form-options">
              <el-checkbox v-model="loginForm.remember">
                记住我
              </el-checkbox>

              <!-- 打开找回密码弹窗 -->
              <button
                class="forget-button"
                type="button"
                @click="handleForgetPassword"
              >
                忘记密码？
              </button>
            </div>

            <!-- 登录按钮 -->
            <el-button
              class="submit-button"
              type="primary"
              :loading="isSubmitting"
              native-type="submit"
            >
              登录
            </el-button>
          </el-form>

          <!-- 其他登录方式 -->
          <div class="other-login">
            <div class="divider">
              <span>其他登录方式</span>
            </div>

            <div class="login-icons">
              <el-icon><Position /></el-icon>
              <el-icon><ChatDotRound /></el-icon>
              <el-icon><Apple /></el-icon>
            </div>
          </div>

          <!-- 注册入口 -->
          <p class="register-tip">
            首次使用？
            <button
              class="register-link"
              type="button"
              @click="switchView('register')"
            >
              点击注册
            </button>
          </p>
        </div>

        <!-- 注册页面暂时占位，下一步再接注册接口 -->
       <!-- 注册表单 -->
<div v-else class="register-form">
  <el-form
    ref="registerFormRef"
    :model="registerForm"
    :rules="registerRules"
    @submit.prevent="handleRegister"
  >
    <!-- 注册邮箱 -->
    <el-form-item prop="email">
      <el-input
        v-model="registerForm.email"
        size="large"
        placeholder="请输入邮箱"
        autocomplete="email"
      >
        <template #prefix>
          <el-icon><Message /></el-icon>
        </template>
      </el-input>
    </el-form-item>

    <!-- 邮箱验证码和发送按钮 -->
    <el-form-item prop="code">
      <div class="code-input-group">
        <el-input
          v-model="registerForm.code"
          size="large"
          placeholder="请输入验证码"
          maxlength="6"
        >
          <template #prefix>
            <el-icon><Key /></el-icon>
          </template>
        </el-input>

        <el-button
          class="send-code-button"
          type="primary"
          :disabled="countdown > 0 || isSendingCode"
          :loading="isSendingCode"
          @click="sendRegisterCode"
        >
          {{ countdown > 0 ? `${countdown}秒后重新发送` : '发送验证码' }}
        </el-button>
      </div>
    </el-form-item>

    <!-- 注册密码 -->
    <el-form-item prop="password">
      <el-input
        v-model="registerForm.password"
        size="large"
        type="password"
        show-password
        placeholder="请输入密码"
        autocomplete="new-password"
      >
        <template #prefix>
          <el-icon><Lock /></el-icon>
        </template>
      </el-input>
    </el-form-item>

    <!-- 确认密码 -->
    <el-form-item prop="confirmPassword">
      <el-input
        v-model="registerForm.confirmPassword"
        size="large"
        type="password"
        show-password
        placeholder="请确认密码"
        autocomplete="new-password"
        @keyup.enter="handleRegister"
      >
        <template #prefix>
          <el-icon><Lock /></el-icon>
        </template>
      </el-input>
    </el-form-item>

    <!-- 提交注册 -->
    <el-button
      class="submit-button"
      type="primary"
      :loading="isRegistering"
      native-type="submit"
    >
      注册
    </el-button>
  </el-form>

  <!-- 返回登录入口 -->
  <p class="register-tip">
    已有账号？
    <button
      class="register-link"
      type="button"
      @click="switchView('login')"
    >
      点击登录
    </button>
  </p>
</div>
      </div>
    </div>
  </el-dialog>
        <!-- 单独显示找回密码窗口，关闭后卸载并清理倒计时 -->
      <ResetPassword
        v-if="showResetPassword"
        :visible="showResetPassword"
        @update:visible="handleResetVisibleChange"
        @switch-to-login="handleSwitchToLogin"
      />
</template>

<script setup>


// 导入 Vue 响应式状态和组件卸载生命周期
import { computed, onBeforeUnmount, ref } from 'vue'

// 导入登录、注册和邮箱验证码接口
import {
  userLogin,
  sendRegisterEmailCode,
  userRegister
} from '../api/user.js'


// 导入找回密码弹窗
import ResetPassword from './ResetPassword.vue'

// 导入登录令牌状态
import { useTokenStore } from '../stores/token.js'

// 导入 Element Plus 消息提示
import { ElMessage } from 'element-plus'

// 导入登录界面需要使用的图标
import {
  User,
  Lock,
  Close,
  Position,
  ChatDotRound,
  Apple,
  Message,
  Key
} from '@element-plus/icons-vue'


// 接收父组件传来的弹窗显示状态
const props = defineProps({
  // 控制登录弹窗是否显示
  visible: {
    type: Boolean,
    default: false
  }
})

// 声明向父组件发送的状态更新事件
const emit = defineEmits(['update:visible'])
// 当前弹窗显示的页面
const currentView = ref('login')

// 控制找回密码弹窗，登录和找回密码分别显示
const showResetPassword = ref(false)

// 从登录窗口切换到找回密码
const handleForgetPassword = () => {
  showResetPassword.value = true
}

// 返回登录时关闭找回密码窗口
const handleSwitchToLogin = () => {
  currentView.value = 'login'
  showResetPassword.value = false
}

// 点击找回密码窗口的关闭按钮时，关闭整个登录流程
const handleResetVisibleChange = (visible) => {
  showResetPassword.value = visible

  if (!visible) {
    closeDialog()
  }
}

// 登录窗口因切换到找回密码而隐藏时，不通知父组件关闭整个流程
const handleLoginDialogClose = () => {
  if (!showResetPassword.value) {
    closeDialog()
  }
}

// 切换登录或注册页面
const switchView = (viewName) => {
  currentView.value = viewName
}

// 保存注册表单输入内容
const registerForm = ref({
  username: '',
  email: '',
  code: '',
  password: '',
  confirmPassword: ''
})

// 保存注册表单组件，用于触发表单校验
const registerFormRef = ref(null)

// 保存发送验证码请求的状态
const isSendingCode = ref(false)

// 保存注册请求的状态
const isRegistering = ref(false)

// 保存验证码重新发送的倒计时秒数
const countdown = ref(0)

// 保存倒计时定时器，组件卸载时清除
let countdownTimer = null

// 定义注册表单的校验规则
const registerRules = {
  // 校验邮箱必填和邮箱格式
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '请输入正确的邮箱格式', trigger: 'blur' }
  ],

  // 校验验证码为六位数字
  code: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
    { pattern: /^\d{6}$/, message: '验证码必须是六位数字', trigger: 'blur' }
  ],

  // 校验密码长度
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 13, message: '密码长度为 6 到 13 个字符', trigger: 'blur' }
  ],

  // 校验确认密码与密码一致
  confirmPassword: [
    { required: true, message: '请确认密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== registerForm.value.password) {
          callback(new Error('两次输入密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ]
}

// 关闭登录弹窗
const closeDialog = () => {
  currentView.value = 'login'
  emit('update:visible', false)
}
// 获取登录令牌状态
const tokenStore = useTokenStore()

// 保存账号密码输入内容
const loginForm = ref({
  account: '',
  password: ''
})

// 保存登录请求的加载状态
const isSubmitting = ref(false)

// 校验输入并调用后端登录接口
const handleLogin = async () => {
  // 去除账号首尾空格
  const account = loginForm.value.account.trim()

  // 确认账号和密码都已填写
  if (!account || !loginForm.value.password) {
    ElMessage.warning('请输入账号和密码')
    return
  }

  // 防止重复提交登录请求
  isSubmitting.value = true

  try {
    // 调用后端账号密码登录接口
    const response = await userLogin({
      account,
      password: loginForm.value.password
    })

    // 读取后端统一响应的数据
    const result = response.data

    // 检查后端业务状态和令牌
    if (result.code !== 200 || !result.data) {
      ElMessage.error(result.message || '登录失败')
      return
    }

    // 保存后端返回的令牌，后续 API 请求会自动附带
    tokenStore.setToken(result.data)

    // 提示登录成功
    ElMessage.success('登录成功')

    // 通知父组件关闭登录弹窗
    emit('update:visible', false)
  } catch (error) {
    // 显示后端返回的错误信息或通用失败提示
    ElMessage.error(error.response?.data?.message || '登录失败，请检查账号和密码')
  } finally {
    // 请求结束后恢复按钮状态
    isSubmitting.value = false
  }
}


  // 请求发送注册邮箱验证码，并启动 60 秒倒计时
const sendRegisterCode = async () => {
  // 去除邮箱首尾空格
  const email = registerForm.value.email.trim()

  // 发送验证码前检查邮箱格式
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    ElMessage.warning('请输入正确的邮箱格式')
    return
  }

  // 将去除空格后的邮箱保存在表单中
  registerForm.value.email = email

  // 开始发送状态
  isSendingCode.value = true

  try {
    // 调用后端发送注册验证码接口
    const response = await sendRegisterEmailCode(email)

    // 读取后端统一响应
    const result = response.data

    // 业务失败时显示后端返回的提示
    if (result.code !== 200) {
      ElMessage.error(result.message || '验证码发送失败')
      return
    }

    // 提示用户检查邮箱
    ElMessage.success('验证码已发送，请检查邮箱')

    // 清除可能存在的旧定时器
    window.clearInterval(countdownTimer)

    // 设置 60 秒重新发送倒计时
    countdown.value = 60
    countdownTimer = window.setInterval(() => {
      countdown.value -= 1

      // 倒计时结束后清除定时器
      if (countdown.value <= 0) {
        window.clearInterval(countdownTimer)
        countdownTimer = null
      }
    }, 1000)
  } catch (error) {
    // 显示后端错误或通用错误提示
    ElMessage.error(error.response?.data?.message || '验证码发送失败')
  } finally {
    // 请求结束后恢复发送按钮
    isSendingCode.value = false
  }
}

// 校验注册表单并提交注册
const handleRegister = async () => {
  // 先执行 Element Plus 表单校验
  try {
    await registerFormRef.value.validate()
  } catch {
    // 校验失败时由表单显示对应字段的提示
    return
  }

  // 开始注册请求状态
  isRegistering.value = true

  try {
    // 调用后端注册接口
    const response = await userRegister(registerForm.value)

    // 读取后端统一响应
    const result = response.data

    // 检查注册结果和后端返回的登录令牌
    if (result.code !== 200 || !result.data) {
      ElMessage.error(result.message || '注册失败')
      return
    }

    // 保存注册成功后返回的令牌
    tokenStore.setToken(result.data)

    // 注册成功后提示用户
    ElMessage.success('注册成功')

    // 清除验证码倒计时
    window.clearInterval(countdownTimer)
    countdownTimer = null
    countdown.value = 0

    // 通知父组件关闭弹窗
    emit('update:visible', false)
  } catch (error) {
    // 显示后端错误或通用错误提示
    ElMessage.error(error.response?.data?.message || '注册失败')
  } finally {
    // 请求结束后恢复注册按钮
    isRegistering.value = false
  }
}

// 组件卸载时清理验证码倒计时
onBeforeUnmount(() => {
  window.clearInterval(countdownTimer)
})

</script>
<style scoped>
/* 弹窗主体 */
.login-dialog :deep(.el-dialog) {
  overflow: hidden;
  padding: 0;
  border-radius: 10px;
}

/* 隐藏 Element Plus 默认标题 */
.login-dialog :deep(.el-dialog__header) {
  display: none;
}

/* 清除默认内容内边距 */
.login-dialog :deep(.el-dialog__body) {
  padding: 0;
}

/* 顶部标签区域 */
.dialog-header {
  position: absolute;
  z-index: 2;
  top: 0;
  right: 0;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  width: 50%;
  height: 52px;
  padding: 0 18px;
  box-sizing: border-box;
  background: #fff;
}

/* 登录和注册标签 */
.dialog-tabs {
  display: flex;
  gap: 24px;
}

/* 标签按钮 */
.tab-item {
  position: relative;
  padding: 14px 4px;
  border: 0;
  color: #9499a0;
  background: transparent;
  cursor: pointer;
  font-size: 16px;
}

/* 当前标签 */
.tab-item.active {
  color: #fb7299;
  font-weight: 600;
}

/* 当前标签底部指示线 */
.tab-item.active::after {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  height: 2px;
  background: #fb7299;
  content: '';
}

/* 关闭按钮 */
.close-button {
  display: flex;
  align-items: center;
  justify-content: center;
  margin-left: 16px;
  padding: 6px;
  border: 0;
  color: #9499a0;
  background: transparent;
  cursor: pointer;
  font-size: 20px;
}

/* 关闭按钮悬停效果 */
.close-button:hover {
  color: #fb7299;
}

/* 弹窗左右布局 */
.dialog-content {
  display: flex;
  min-height: 390px;
}

/* 左侧图片区域 */
.login-image {
  width: 50%;
  overflow: hidden;
  background: linear-gradient(145deg, #ffe4ee, #e0ecff);
}

/* 右侧登录区域 */
.login-panel {
  width: 50%;
  box-sizing: border-box;
  padding: 72px 36px 28px;
  background: #fff;
}

/* 登录标题 */
.login-form h2,
.register-placeholder h2 {
  margin: 0 0 8px;
  color: #18191c;
  font-size: 24px;
  font-weight: 600;
}

/* 登录副标题 */
.login-subtitle {
  margin: 0 0 24px;
  color: #9499a0;
  font-size: 14px;
}

/* 输入框间距 */
.login-form :deep(.el-form-item) {
  margin-bottom: 16px;
}

/* 输入框样式 */
.login-form :deep(.el-input__wrapper) {
  min-height: 42px;
  box-shadow: 0 0 0 1px #dcdfe6;
}

/* 输入框聚焦样式 */
.login-form :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #fb7299;
}

/* 输入框图标 */
.login-form :deep(.el-input__prefix-inner svg) {
  color: #9499a0;
}

/* 表单辅助操作 */
.form-options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 4px 0 18px;
}

/* 忘记密码按钮 */
.forget-button,
.register-link,
.back-login-button {
  padding: 0;
  border: 0;
  color: #00aeec;
  background: transparent;
  cursor: pointer;
  font-size: 14px;
}

/* 登录按钮 */
.submit-button {
  width: 100%;
  height: 42px;
  border-color: #fb7299;
  background: #fb7299;
  font-size: 16px;
  font-weight: 600;
}

/* 登录按钮悬停效果 */
.submit-button:hover {
  border-color: #fc8bab;
  background: #fc8bab;
}

/* 其他登录方式 */
.other-login {
  margin-top: 26px;
}

/* 分割线 */
.divider {
  display: flex;
  align-items: center;
  gap: 12px;
  color: #9499a0;
  font-size: 12px;
}

.divider::before,
.divider::after {
  flex: 1;
  height: 1px;
  background: #f1f2f3;
  content: '';
}

/* 第三方登录图标 */
.login-icons {
  display: flex;
  justify-content: center;
  gap: 28px;
  margin-top: 14px;
  color: #61666d;
  font-size: 22px;
}

/* 图标悬停效果 */
.login-icons .el-icon {
  cursor: pointer;
}

.login-icons .el-icon:hover {
  color: #fb7299;
}

/* 注册提示 */
.register-tip {
  margin: 22px 0 0;
  color: #9499a0;
  font-size: 14px;
  text-align: center;
}

/* 注册占位内容 */
.register-placeholder {
  padding-top: 60px;
  text-align: center;
}

/* 注册占位说明 */
.register-placeholder p {
  margin: 20px 0;
  color: #9499a0;
}

/* 移动端适配 */
@media (max-width: 700px) {
  .login-dialog {
    width: calc(100% - 24px) !important;
  }

  .login-image {
    display: none;
  }

  .login-panel,
  .dialog-header {
    width: 100%;
  }

  .dialog-header {
    justify-content: space-between;
  }

  .login-panel {
    padding: 72px 24px 24px;
  }
}

/* 注册表单与登录表单使用相同的纵向布局 */
.register-form {
  display: flex;
  flex-direction: column;
}

/* 注册表单输入项间距 */
.register-form :deep(.el-form-item) {
  margin-bottom: 12px;
}

/* 注册表单输入框高度 */
.register-form :deep(.el-input__wrapper) {
  min-height: 42px;
  box-shadow: 0 0 0 1px #dcdfe6;
}

/* 注册表单输入框聚焦效果 */
.register-form :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #fb7299;
}

/* 验证码输入框和按钮并排显示 */
.code-input-group {
  display: flex;
  width: 100%;
  gap: 8px;
}

/* 验证码输入框占据剩余空间 */
.code-input-group .el-input {
  flex: 1;
  min-width: 0;
}

/* 发送验证码按钮保持稳定宽度 */
.send-code-button {
  width: 132px;
  flex: 0 0 132px;
  border-color: #fb7299;
  background: #fb7299;
}
</style>