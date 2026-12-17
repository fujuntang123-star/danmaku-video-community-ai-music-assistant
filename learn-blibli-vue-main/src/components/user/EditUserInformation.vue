
<template>
  <div class="edit-profile-content">

    <el-divider content-position="left">个人资料</el-divider>

    <el-form
        :model="form"
        :rules="rules"
        ref="formRef"
        label-width="100px"
        class="edit-form"
    >
      <!-- 头像上传 -->
      <el-form-item label="头像" prop="userPic">
        <el-upload
            class="avatar-uploader"
            action="/api/file/uploadImage"
            :headers="{'Authorization': tokenStore.token}"
            :show-file-list="false"
            :on-success="handleAvatarSuccess"
            :before-upload="beforeAvatarUpload"
            :disabled="isSaving || isUploading"
            :on-error="handleAvatarError"
            name="image"
        >
          <img v-if="form.userPic" :src="form.userPic" class="avatar-preview" alt="头像加载失败"/>
          <el-icon v-else class="avatar-uploader-icon">
            <Plus/>
          </el-icon>
        </el-upload>
      </el-form-item>

      <!-- 昵称 -->
      <el-form-item label="昵称" prop="nickname">
        <el-input v-model="form.nickname" placeholder="请输入昵称"/>
      </el-form-item>

      <!-- 使用数字类型，与后端 sex 字段对应 -->
        <el-form-item label="性别" prop="sex">
        <el-radio-group v-model="form.sex">
            <el-radio :value="1">男</el-radio>
            <el-radio :value="2">女</el-radio>
            <el-radio :value="0">保密</el-radio>
        </el-radio-group>
        </el-form-item>

      <el-form-item label="邮箱">
        <div class="info-value readonly">{{ userInfo.email }}</div>
      </el-form-item>

      <!-- 个人简介 -->
      <el-form-item label="个人简介" prop="introduction">
        <el-input
            v-model="form.introduction"
            type="textarea"
            :rows="4"
            placeholder="介绍一下你自己吧"
        />
      </el-form-item>
      <el-form-item label="注册时间:">
        <div class="info-value readonly">{{ formatDate(userInfo.createTime) }}</div>
      </el-form-item>

      <!-- 请求期间禁用重复操作 -->
            <el-form-item>
            <el-button
                type="primary"
                :loading="isSaving"
                :disabled="isUploading"
                @click="submitForm(formRef)"
            >
                保存修改
            </el-button>

            <el-button
                :disabled="isSaving || isUploading"
                @click="resetForm(formRef)"
            >
                重置
            </el-button>
            </el-form-item>
    </el-form>
  </div>
</template>


<style scoped>
.edit-profile-content {
  padding: 32px 40px;
  background-color: #fff;
  border-radius: 8px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
  max-width: 1000px;
  margin: 0 auto;
}

.info-section {
  margin-bottom: 32px;
}

:deep(.el-divider__text) {
  font-size: 18px;
  font-weight: 500;
  color: #303133;
  padding: 0 24px;
}

:deep(.el-form-item.is-required:not(.is-no-asterisk)) {
  margin-top: 20px;
}

.info-value {
  font-size: 14px;
  color: #303133;
  font-weight: 500;
  line-height: 32px;
}

.info-value.readonly {
  text-align: right;
  padding-right: 20px;
  color: #606266;
}

.edit-form {
  max-width: 800px;
  margin: 24px auto 0;
  padding: 0 20px;
}

.avatar-uploader {
  text-align: center;
}

.avatar-uploader :deep(.el-upload) {
  border: 2px dashed #d9d9d9;
  border-radius: 50%;
  cursor: pointer;
  position: relative;
  overflow: hidden;
  transition: border-color 0.3s;
  width: 140px;
  height: 140px;
}

.avatar-uploader :deep(.el-upload:hover) {
  border-color: #fb7299;
}

.avatar-uploader-icon {
  font-size: 32px;
  width: 140px;
  height: 140px;
  line-height: 140px;
}

.avatar-preview {
  width: 140px;
  height: 140px;
  border-radius: 50%;
  object-fit: cover;
}

:deep(.el-button--primary) {
  background-color: #fb7299;
  border-color: #fb7299;
}

:deep(.el-button--primary:hover) {
  background-color: #fc8bab;
  border-color: #fc8bab;
}

:deep(.el-form-item) {
  margin-bottom: 32px;
}

:deep(.el-form-item__label) {
  font-size: 15px;
  padding-right: 24px;
}

:deep(.el-input__inner) {
  height: 40px;
  line-height: 40px;
  font-size: 15px;
}

:deep(.el-textarea__inner) {
  font-size: 15px;
  padding: 12px 16px;
  min-height: 120px;
}

:deep(.el-button) {
  padding: 12px 24px;
  font-size: 15px;
  height: 44px;
}

.info-value.readonly {
  font-size: 15px;
  padding: 8px 16px;
  background-color: #f5f7fa;
  border-radius: 4px;
  min-height: 40px;
  line-height: 24px;
  display: flex;
  align-items: center;
}

/* 响应式设计优化 */
@media (max-width: 1200px) {
  .edit-profile-content {
    max-width: 900px;
    padding: 24px 32px;
  }
  
  .edit-form {
    max-width: 700px;
  }
}

@media (max-width: 768px) {
  .edit-profile-content {
    padding: 20px;
    margin: 0 16px;
  }
  
  .edit-form {
    padding: 0;
  }
  
  :deep(.el-form-item__label) {
    padding-right: 16px;
  }
}
</style> 












<script setup>
// 导入响应式状态和监听方法
import { ref, computed, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { cleanupPendingUpload } from '../../api/userVideo.js'

// 使用学习项目已有的登录状态和用户资料状态
import { useTokenStore } from '../../stores/token.js'
import { useUserInfoStore } from '../../stores/userInfo.js'

// 导入保存资料和重新获取资料的接口
import {
  updateUserInfo,
  getCurrentUserInfo
} from '../../api/user.js'

const tokenStore = useTokenStore()
const userInfoStore = useUserInfoStore()

// 保存表单组件及请求状态
const formRef = ref(null)
const isSaving = ref(false)
const isUploading = ref(false)
// 记录本次资料编辑中上传的头像
const pendingAvatarUrls = new Set()

// 清理一个本次上传的头像
const cleanupPendingAvatar = async (url) => {
  if (!pendingAvatarUrls.has(url)) return true

  try {
    const response = await cleanupPendingUpload(url)

    if (response.data.code !== 200) {
      throw new Error(response.data.message || '头像清理失败')
    }

    pendingAvatarUrls.delete(url)
    return true
  } catch (error) {
    console.warn('清理临时头像失败:', error)
    return false
  }
}

// 清理本次资料编辑上传过的头像
const cleanupPendingAvatarUploads = async () => {
  const results = await Promise.all(
    [...pendingAvatarUrls].map(cleanupPendingAvatar)
  )

  return results.every(Boolean)
}
// 从共享状态中读取当前用户资料
const userInfo = computed(() => userInfoStore.info || {})

// 表单只保存允许用户编辑的字段
const form = ref({
  nickname: '',
  userPic: '',
  sex: 0,
  introduction: ''
})

// 保留原项目的长度要求，并与后端的非空白字符校验对齐
const rules = {
  nickname: [
    { required: true, message: '请输入昵称', trigger: 'blur' },
    {
      pattern: /^\S{2,12}$/,
      message: '昵称需为2～12个字符，不能包含空格',
      trigger: 'blur'
    }
  ],
  introduction: [
    { required: true, message: '请输入个人简介', trigger: 'blur' },
    {
      pattern: /^\S{5,100}$/,
      message: '简介需为5～100个字符，不能包含空格或换行',
      trigger: 'blur'
    }
  ]
}

// 用已保存的用户资料初始化表单，也用于取消尚未保存的修改
const initForm = () => {
  const info = userInfo.value

  form.value = {
    nickname: info.nickname || '',
    userPic: info.userPic || '',
    sex: Number(info.sex ?? 0),
    introduction: info.introduction || ''
  }
}

// 用户资料可能在组件显示后才加载完成，因此监听资料变化
watch(
  () => userInfoStore.info,
  () => {
    initForm()
    formRef.value?.clearValidate()
  },
  { immediate: true }
)

// 上传头像前检查文件类型和大小
const beforeAvatarUpload = (image) => {
  if (isUploading.value || isSaving.value) return false

  const isImage = ['image/jpeg', 'image/png'].includes(image.type)
  const isWithinLimit = image.size / 1024 / 1024 < 10

  if (!isImage) {
    ElMessage.error('头像只能是 JPG 或 PNG 格式')
    return false
  }

  if (!isWithinLimit) {
    ElMessage.error('头像大小不能超过 10MB')
    return false
  }

  isUploading.value = true
  return true
}

// 上传成功只更新表单中的头像地址，保存修改后才更新个人资料
const handleAvatarSuccess = (response) => {
  isUploading.value = false

  if (
    response.code !== 200 ||
    typeof response.data !== 'string' ||
    !response.data
  ) {
    ElMessage.error(response.message || '头像上传失败')
    return
  }

  form.value.userPic = response.data
  pendingAvatarUrls.add(response.data)
  ElMessage.success('头像上传成功，请点击保存修改')
}

// 网络或服务器错误时恢复上传状态
const handleAvatarError = () => {
  isUploading.value = false
  ElMessage.error('头像上传失败，请稍后重试')
}

// 校验表单并保存个人资料
const submitForm = async (formEl) => {
  if (!formEl || isSaving.value || isUploading.value) return

  try {
    await formEl.validate()
  } catch {
    // 校验失败时，由表单显示对应字段的错误
    return
  }

  isSaving.value = true

  try {
    const response = await updateUserInfo({
      nickname: form.value.nickname,
      userPic: form.value.userPic,
      sex: form.value.sex,
      introduction: form.value.introduction
    })

    if (response.data.code !== 200) {
      ElMessage.error(response.data.message || '个人资料更新失败')
      return
    }
    const cleaned = await cleanupPendingAvatarUploads()

if (!cleaned) {
  ElMessage.warning('头像临时文件清理失败，可能仍残留在云端')
}

    ElMessage.success('个人资料更新成功')

    // 保存成功后重新获取资料，让其他组件同步显示最新内容
    try {
      const latestResponse = await getCurrentUserInfo()
      const result = latestResponse.data

      if (result.code !== 200 || !result.data) {
        ElMessage.warning('资料已保存，但刷新资料失败，请刷新页面')
        return
      }

      userInfoStore.setInfo(result.data)
    } catch {
      ElMessage.warning('资料已保存，但刷新资料失败，请刷新页面')
    }
  } catch (error) {
    ElMessage.error(
      error.response?.data?.message || '保存失败，请稍后重试'
    )
  } finally {
    isSaving.value = false
  }
}

// 重置资料前清理尚未保存的新头像
const resetForm = async (formEl) => {
  if (isSaving.value || isUploading.value) return

  const cleaned = await cleanupPendingAvatarUploads()

  if (!cleaned) {
    ElMessage.warning('头像临时文件清理失败，可能仍残留在云端')
  }

  initForm()
  formEl?.clearValidate()
}

// 将后端注册时间转换为中文日期
const formatDate = (dateString) => {
  if (!dateString) return '未知'

  // 兼容后端返回的 yyyy-MM-dd HH:mm:ss 格式
  const date = new Date(String(dateString).replace(' ', 'T'))
  if (Number.isNaN(date.getTime())) return '未知'

  return date.toLocaleDateString('zh-CN', {
    year: 'numeric',
    month: 'long',
    day: 'numeric'
  })
}
</script>