<template>
  <el-dialog
    :model-value="props.visible"
    width="400px"
    :show-close="false"
    :close-on-click-modal="false"
    class="reset-dialog"
    @update:model-value="emit('update:visible', $event)"
  >
    <!-- 标题和自定义关闭按钮 -->
    <div class="reset-header">
      <h3>找回密码</h3>

      <button
        class="close-button"
        type="button"
        aria-label="关闭找回密码"
        @click="emit('update:visible', false)"
      >
        <el-icon><Close /></el-icon>
      </button>
    </div>

    <div class="reset-content">
      <p class="subtitle">通过邮箱验证找回密码</p>

      <!-- 表单提交前统一校验所有字段 -->
      <el-form
        ref="resetFormRef"
        :model="resetForm"
        :rules="resetRules"
        label-width="0"
        class="reset-form"
        @submit.prevent="handleReset"
      >
        <!-- 注册邮箱 -->
        <el-form-item prop="email">
          <el-input
            v-model.trim="resetForm.email"
            placeholder="请输入注册邮箱"
            autocomplete="email"
            :prefix-icon="Message"
          />
        </el-form-item>

        <!-- 邮箱验证码和发送按钮 -->
        <el-form-item prop="code">
          <div class="code-input-group">
            <el-input
              v-model.trim="resetForm.code"
              placeholder="请输入验证码"
              maxlength="6"
              autocomplete="one-time-code"
              :prefix-icon="Key"
            />

            <el-button
              class="send-code-button"
              type="primary"
              :loading="isSendingCode"
              :disabled="countdown > 0 || isSendingCode || isSubmitting"
              @click="sendEmailCode"
            >
              {{ countdown > 0 ? `${countdown}秒后重新发送` : '发送验证码' }}
            </el-button>
          </div>
        </el-form-item>

        <!-- prop 必须与表单数据、校验规则中的 password 对应 -->
        <el-form-item prop="password">
          <el-input
            v-model="resetForm.password"
            type="password"
            show-password
            placeholder="请输入新密码"
            autocomplete="new-password"
            :prefix-icon="Lock"
          />
        </el-form-item>

        <!-- 再次确认新密码 -->
        <el-form-item prop="confirmPassword">
          <el-input
            v-model="resetForm.confirmPassword"
            type="password"
            show-password
            placeholder="请确认新密码"
            autocomplete="new-password"
            :prefix-icon="Lock"
          />
        </el-form-item>

        <!-- 使用表单提交，支持点击按钮和按回车 -->
        <el-button
          class="submit-button"
          type="primary"
          native-type="submit"
          :loading="isSubmitting"
          :disabled="isSendingCode"
        >
          重置密码
        </el-button>

        <!-- 通知登录组件切回登录窗口 -->
        <div class="back-login">
          <button
            class="back-link"
            type="button"
            :disabled="isSubmitting"
            @click="emit('switch-to-login')"
          >
            返回登录
          </button>
        </div>
      </el-form>
    </div>
  </el-dialog>
</template>

<script setup>
// 导入表单状态和卸载生命周期
import { ref, onBeforeUnmount } from 'vue'
import { ElMessage } from 'element-plus'
import { Close, Message, Key, Lock } from '@element-plus/icons-vue'
import { sendResetEmailCode, resetPassword } from '../api/user.js'

// 接收父组件控制的显示状态
const props = defineProps({
  visible: {
    type: Boolean,
    default: false
  }
})

// 分别通知父组件关闭弹窗或返回登录
const emit = defineEmits(['update:visible', 'switch-to-login'])

// 保存表单组件和输入内容
const resetFormRef = ref(null)
const resetForm = ref({
  email: '',
  code: '',
  password: '',
  confirmPassword: ''
})

// 保存请求状态和重新发送倒计时
const isSendingCode = ref(false)
const isSubmitting = ref(false)
const countdown = ref(0)
let countdownTimer = null

// 组件卸载后，忽略尚未结束的请求对界面的更新
let isDisposed = false

// 表单字段校验规则
const resetRules = {
  email: [
    { required: true, message: '请输入注册邮箱', trigger: 'blur' },
    { type: 'email', message: '请输入正确的邮箱格式', trigger: 'blur' }
  ],
  code: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
    { pattern: /^\d{6}$/, message: '验证码必须是六位数字', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    {
      pattern: /^(?=.*[a-zA-Z])(?=.*\d)[a-zA-Z\d]{6,15}$/,
      message: '密码需为6～15位字母和数字，且两者都包含',
      trigger: 'blur'
    }
  ],
  confirmPassword: [
    { required: true, message: '请确认新密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== resetForm.value.password) {
          callback(new Error('两次输入的密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ]
}

// 发送验证码时，只校验邮箱，不要求先填写完整表单
const sendEmailCode = async () => {
  if (
    !resetFormRef.value ||
    isSendingCode.value ||
    countdown.value > 0 ||
    isSubmitting.value
  ) return

  try {
    await resetFormRef.value.validateField('email')
  } catch {
    return
  }

  isSendingCode.value = true

  try {
    const response = await sendResetEmailCode(resetForm.value.email)
    if (isDisposed) return

    // HTTP 请求成功后，还要检查后端业务状态
    const result = response.data
    if (result.code !== 200) {
      ElMessage.error(result.message || '验证码发送失败')
      return
    }

    ElMessage.success('验证码已发送，请注意查收邮箱')

    // 发送成功后才开始倒计时
    window.clearInterval(countdownTimer)
    countdown.value = 60
    countdownTimer = window.setInterval(() => {
      countdown.value -= 1

      if (countdown.value <= 0) {
        window.clearInterval(countdownTimer)
        countdownTimer = null
      }
    }, 1000)
  } catch (error) {
    if (!isDisposed) {
      ElMessage.error(
        error.response?.data?.message || '验证码发送失败，请稍后重试'
      )
    }
  } finally {
    isSendingCode.value = false
  }
}

// 校验完整表单并提交新密码
const handleReset = async () => {
  if (!resetFormRef.value || isSubmitting.value || isSendingCode.value) return

  try {
    await resetFormRef.value.validate()
  } catch {
    // 字段错误由表单直接显示
    return
  }

  isSubmitting.value = true

  try {
    // 确认密码只参与前端校验，不提交给后端
    const response = await resetPassword({
      email: resetForm.value.email,
      code: resetForm.value.code,
      password: resetForm.value.password
    })
    if (isDisposed) return

    const result = response.data
    if (result.code !== 200) {
      ElMessage.error(result.message || '密码重置失败')
      return
    }

    ElMessage.success('密码重置成功，请使用新密码登录')

    // 成功后返回登录窗口，组件卸载时会清理表单和定时器
    emit('switch-to-login')
  } catch (error) {
    if (!isDisposed) {
      ElMessage.error(
        error.response?.data?.message || '密码重置失败，请稍后重试'
      )
    }
  } finally {
    isSubmitting.value = false
  }
}

// 返回登录或关闭窗口时，清理验证码定时器
onBeforeUnmount(() => {
  isDisposed = true
  window.clearInterval(countdownTimer)
})
</script>

<style scoped>
/* 隐藏默认标题区域，使用上方自定义标题 */
.reset-dialog :deep(.el-dialog__header) {
  display: none;
}

.reset-dialog :deep(.el-dialog__body) {
  padding: 0;
}

/* 保留原项目的标题布局 */
.reset-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20px 20px 0;
}

.reset-header h3 {
  margin: 0;
  font-size: 20px;
  color: #18191c;
}

.close-button {
  display: flex;
  padding: 4px;
  border: 0;
  background: transparent;
  color: #909399;
  font-size: 18px;
  cursor: pointer;
}

.close-button:hover {
  color: #fb7299;
}

/* 正文和表单间距 */
.reset-content {
  padding: 20px;
}

.subtitle {
  margin: 0 0 24px;
  text-align: center;
  color: #61666d;
  font-size: 14px;
}

.reset-form :deep(.el-form-item) {
  margin-bottom: 20px;
}

.reset-form :deep(.el-input__wrapper) {
  height: 40px;
  box-sizing: border-box;
  padding: 1px 12px;
  box-shadow: 0 0 0 1px #dcdfe6;
}

.reset-form :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px #fb7299;
}

.reset-form :deep(.el-input__inner) {
  height: 38px;
  font-size: 14px;
}

/* 输入框允许缩小，防止验证码按钮挤出表单 */
.code-input-group {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.code-input-group :deep(.el-input) {
  flex: 1;
  min-width: 0;
}

.send-code-button {
  flex: 0 0 120px;
  height: 40px;
  margin: 0;
  padding: 0 8px;
  font-size: 14px;
}

/* 保留原项目的粉色按钮 */
.send-code-button:not(:disabled),
.submit-button {
  background-color: #fb7299;
  border-color: #fb7299;
}

.send-code-button:not(:disabled):hover,
.submit-button:not(:disabled):hover {
  background-color: #fc8bab;
  border-color: #fc8bab;
}

.submit-button {
  width: 100%;
  height: 40px;
  margin-top: 20px;
}

.back-login {
  margin-top: 16px;
  text-align: center;
}

.back-link {
  padding: 0;
  border: 0;
  background: transparent;
  color: #00aeec;
  font-size: 14px;
  cursor: pointer;
}

.back-link:hover {
  color: #fb7299;
}
</style>