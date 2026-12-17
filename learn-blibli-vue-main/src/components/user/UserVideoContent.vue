<template>
  <div class="video-content">

        <!-- 原项目右上方的发布视频入口 -->
    <div class="button-container">
      <el-button type="primary" @click="openPublishDrawer">
        <el-icon><VideoCamera /></el-icon>
        发布视频
      </el-button>
    </div>

    <!-- 请求尚未结束时，不提前展示“没有视频” -->
    <div v-if="isLoading" class="loading-state">
      <el-skeleton :rows="5" animated />
    </div>

    <!-- 请求失败时展示错误，并允许重新请求当前页 -->
    <div v-else-if="errorMessage" class="empty-state">
      <el-empty :description="errorMessage">
        <el-button type="primary" @click="loadVideos">
          重新加载
        </el-button>
      </el-empty>
    </div>

    <!-- 请求成功且当前用户没有视频 -->
    <div v-else-if="pagination.total === 0" class="empty-state">
            <!-- 原项目在没有视频时也提供投稿入口 -->
      <el-empty description="还没有发布过视频哦">
        <el-button type="primary" @click="openPublishDrawer">
          <el-icon><VideoCamera /></el-icon>
          立即投稿
        </el-button>
      </el-empty>
    </div>

    <!-- 视频卡片和分页使用同一个展示分支 -->
    <template v-else>
      <div class="video-list">
        <!-- 使用视频 ID 作为唯一标识 -->
        <div
          v-for="video in videos"
          :key="video.id"
          class="video-card"
        >
          <!-- 左侧封面，沿用原项目的横向卡片结构 -->
          <div class="video-cover-wrap">
            <img
              :src="video.cover"
              :alt="video.title"
              class="video-cover"
            >
          </div>

          <!-- 右侧标题、简介及时间信息 -->
          <div class="video-info">
                        <!-- 原项目的视频操作菜单，放在卡片右上角 -->
            <div class="video-actions">
              <el-dropdown
                trigger="click"
                :disabled="isDeleting || publishBusy"
                @command="handleVideoCommand"
              >
                <button
                  class="action-button"
                  type="button"
                  aria-label="视频操作"
                  :disabled="isDeleting || publishBusy"
                >
                  <el-icon><MoreFilled /></el-icon>
                </button>

                <template #dropdown>
                  <el-dropdown-menu>
                    <!-- command 携带操作类型及对应视频 -->
                    <el-dropdown-item
                      :command="{ type: 'edit', video }"
                    >
                      <el-icon><Edit /></el-icon>
                      编辑
                    </el-dropdown-item>

                    <el-dropdown-item
                      :command="{ type: 'delete', video }"
                    >
                      <el-icon><Delete /></el-icon>
                      删除
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>  
            <h3 class="video-title">{{ video.title }}</h3>

            <p class="video-description">
              简介：{{ video.content }}
            </p>

            <div class="video-meta">
              <span>
                发布时间：{{ formatDate(video.createTime) }}
              </span>
              <span>
                更新时间：{{ formatDate(video.updateTime) }}
              </span>
            </div>
          </div>
        </div>
      </div>

      <!-- 总条数大于零但当前页为空时，仍保留分页供用户切回 -->
      <el-empty
        v-if="videos.length === 0"
        description="当前页没有视频，请切换页码"
      />

      <div class="pagination-container">
        <el-pagination
          :current-page="pagination.pageNum"
          :page-size="pagination.pageSize"
          :page-sizes="[5, 10, 20, 50]"
          :total="pagination.total"
          :disabled="isLoading"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @update:current-page="handlePageChange"
          @update:page-size="handleSizeChange"
        />
      </div>
    </template>
        <!-- 抽屉独立于列表的加载和空状态，始终可以正常显示 -->
    <el-drawer
      v-model="drawerVisible"
      :title="isEdit ? '编辑视频' : '发布视频'"
      direction="rtl"
      size="40%"
      :before-close="beforePublishClose"
      :close-on-click-modal="false"
      :close-on-press-escape="!publishBusy"
      @closed="resetPublishForm"
    >
      <el-form
        ref="publishFormRef"
        :model="publishForm"
        :rules="publishRules"
        label-width="80px"
        @submit.prevent="submitPublish"
      >
        <!-- 视频标题 -->
        <el-form-item label="标题" prop="title">
          <el-input
            v-model.trim="publishForm.title"
            placeholder="请输入视频标题"
            :disabled="isPublishing"
          />
        </el-form-item>

        <!-- 上传完成后，使用后端返回的地址展示封面 -->
        <el-form-item label="封面" prop="cover">
          <el-upload
            ref="coverUploadRef"
            class="cover-uploader"
            action="/api/file/uploadImage"
            name="image"
            accept=".jpg,.jpeg,.png"
            :headers="uploadHeaders"
            :show-file-list="false"
            :disabled="publishBusy"
            :before-upload="beforeCoverUpload"
            :on-success="handleCoverSuccess"
            :on-error="handleCoverError"
          >
            <img
              v-if="publishForm.cover"
              :src="publishForm.cover"
              class="cover-preview"
              alt="视频封面"
            >
            <el-icon v-else class="cover-plus"><Plus /></el-icon>
          </el-upload>

          <p v-if="coverUploading" class="upload-status">
            封面上传中……
          </p>
        </el-form-item>

        <!-- 上传视频时，字段名必须是后端要求的 video -->
        <el-form-item label="视频文件" prop="videoUrl">
          <div class="video-upload-area">
            <el-upload
              ref="videoUploadRef"
              class="video-uploader"
              action="/api/file/uploadVideo"
              name="video"
              accept=".mp4,.mov,.avi"
              :headers="uploadHeaders"
              :show-file-list="false"
              :limit="1"
              :disabled="publishBusy || !!publishForm.videoUrl"
              :before-upload="beforeVideoUpload"
              :on-success="handleVideoSuccess"
              :on-error="handleVideoError"
            >
              <div class="video-upload-box">
                <template v-if="!publishForm.videoUrl">
                  <el-icon class="upload-icon">
                    <VideoCamera />
                  </el-icon>
                  <div class="upload-text">
                    {{ videoUploading ? '视频上传中……' : '点击上传视频' }}
                  </div>
                  <div class="upload-tip">
                    支持 mp4 / mov / avi，小于 20MB
                  </div>
                </template>

                <div v-else class="video-preview">
                  <el-icon class="success-icon">
                    <CircleCheckFilled />
                  </el-icon>
                  <span class="file-name">{{ videoFileName }}</span>
                </div>
              </div>
            </el-upload>

            <!-- 移除按钮放在上传区域外，避免点击时打开文件选择框 -->
            <el-button
              v-if="publishForm.videoUrl"
              type="danger"
              size="small"
              :disabled="publishBusy"
              @click="removeUploadedVideo"
            >
              移除视频
            </el-button>
          </div>
        </el-form-item>

        <!-- 视频介绍 -->
        <el-form-item label="视频介绍" prop="content">
          <el-input
            v-model.trim="publishForm.content"
            type="textarea"
            :rows="4"
            placeholder="请输入视频介绍"
            :disabled="isPublishing"
          />
        </el-form-item>

        <!-- 上传完成并通过校验后，才能正式发布 -->
        <el-form-item>
          <el-button
            type="primary"
            native-type="submit"
            :loading="isPublishing"
            :disabled="coverUploading || videoUploading"
          >
            {{ isEdit ? '保存修改' : '发布' }}
          </el-button>

          <el-button
            :disabled="publishBusy"
           @click="resetEditorForm"
          >
            重置
          </el-button>
        </el-form-item>
      </el-form>
    </el-drawer>
  </div>
</template>




<script setup>
import { computed, ref, watch } from 'vue'
// 消息提示和删除确认弹窗
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  VideoCamera,
  Plus,
  CircleCheckFilled,
  MoreFilled,
  Edit,
  Delete
} from '@element-plus/icons-vue'


import { useTokenStore } from '../../stores/token.js'
import {
  getUserVideos,
  publishVideo,
  updateVideo,
  deleteVideo,
  cleanupPendingUpload
} from '../../api/userVideo.js'


// 当前组件位于 components/user，需要返回两层进入 utils
import { formatDate } from '../../utils/format.js'

// 保存当前页的视频列表
const videos = ref([])

// 分页状态与原项目一致，默认第一页、每页五条
const pagination = ref({
  pageNum: 1,
  pageSize: 5,
  total: 0
})

// 区分正在加载、请求失败和没有视频
const isLoading = ref(false)
const errorMessage = ref('')

// 标记最新一次请求，避免较早的请求覆盖较新的分页结果
let latestRequestId = 0

// 根据当前分页参数查询视频
const loadVideos = async () => {
  const requestId = ++latestRequestId

  isLoading.value = true
  errorMessage.value = ''

  try {
    const response = await getUserVideos({
      pageNum: pagination.value.pageNum,
      pageSize: pagination.value.pageSize
    })

    // 已经发起了更新的请求时，忽略本次结果
    if (requestId !== latestRequestId) return

    const result = response.data

    // HTTP 请求完成后，仍然需要检查后端业务状态
    if (result.code !== 200) {
      throw new Error(result.message || '获取视频列表失败')
    }

    // 检查返回结构，避免把异常数据误认为没有视频
    if (!result.data || !Array.isArray(result.data.items)) {
      throw new Error('视频列表返回格式异常')
    }

    videos.value = result.data.items
    pagination.value.total = Number(result.data.total) || 0
  } catch (error) {
    if (requestId !== latestRequestId) return

    errorMessage.value =
      error.response?.data?.message ||
      error.message ||
      '获取视频列表失败，请稍后重试'
  } finally {
    // 只有最新请求能够结束当前加载状态
    if (requestId === latestRequestId) {
      isLoading.value = false
    }
  }
}

// 切换页码时修改状态，下面的 watch 会负责重新查询
const handlePageChange = (pageNum) => {
  pagination.value.pageNum = pageNum
}

// 改变每页条数时回到第一页，避免停留在不存在的页码
const handleSizeChange = (pageSize) => {
  pagination.value.pageSize = pageSize
  pagination.value.pageNum = 1
}

// 统一监听分页变化，避免在多个处理函数中重复发送请求
watch(
  () => [pagination.value.pageNum, pagination.value.pageSize],
  loadVideos,

  // 组件创建时也立即查询一次
  { immediate: true }
)



// 上传组件直接发送请求，需要手动附带登录令牌
const tokenStore = useTokenStore()
const uploadHeaders = computed(() => ({
  Authorization: tokenStore.token
}))

// 控制发布抽屉和表单组件
const drawerVisible = ref(false)
const publishFormRef = ref(null)
const coverUploadRef = ref(null)
const videoUploadRef = ref(null)

// 区分发布模式和编辑模式
const isEdit = ref(false)

// 编辑时记录视频 ID，提交修改时发送给后端
const currentEditId = ref(null)

// 保存打开编辑窗口时的资料，供“重置”按钮恢复
const originalVideo = ref(null)

// 删除确认和删除请求期间，禁止重复操作
const isDeleting = ref(false)

// 文件上传成功后，将返回的地址保存在表单中
const publishForm = ref({
  title: '',
  cover: '',
  videoUrl: '',
  content: ''
})

// 上传和发布分别记录状态，避免文件尚未上传完成就提交
const coverUploading = ref(false)
const videoUploading = ref(false)
const isPublishing = ref(false)
const videoFileName = ref('')


// 只记录当前表单中新上传的文件，不记录编辑时原来已发布的地址
const pendingUploadUrls = new Set()

// 将成功上传的新文件加入待清理列表
const rememberPendingUpload = (url) => {
  pendingUploadUrls.add(url)
}

// 清理一个本次上传的临时文件；后端确认处理后再从列表移除
const cleanupPendingFile = async (url) => {
  if (!pendingUploadUrls.has(url)) return true

  try {
    const response = await cleanupPendingUpload(url)
    const result = response.data

    if (result.code !== 200) {
      throw new Error(result.message || '临时文件清理失败')
    }

    pendingUploadUrls.delete(url)
    return true
  } catch (error) {
    console.warn('清理临时上传文件失败:', error)
    return false
  }
}

// 清理本表单里登记过的所有临时文件
const cleanupPendingFiles = async () => {
  const results = await Promise.all(
    [...pendingUploadUrls].map(cleanupPendingFile)
  )

  return results.every(Boolean)
}
// 任意请求进行中时，限制关闭和重置操作
const publishBusy = computed(() =>
  coverUploading.value || videoUploading.value || isPublishing.value
)

// 标题规则与当前后端一致；视频地址在前端也设为必填
const publishRules = {
  title: [
    { required: true, message: '请输入视频标题', trigger: 'blur' },
    {
      pattern: /^\S{2,20}$/,
      message: '标题需为2～20个字符，不能包含空格',
      trigger: 'blur'
    }
  ],
  cover: [
    { required: true, message: '请上传视频封面', trigger: 'change' }
  ],
  videoUrl: [
    { required: true, message: '请上传视频文件', trigger: 'change' }
  ],
  content: [
    { required: true, message: '请输入视频介绍', trigger: 'blur' }
  ]
}

// 清空表单和上传组件中的文件记录
const resetPublishForm = () => {
      // 关闭抽屉或重新发布时，清除编辑模式
  isEdit.value = false
  currentEditId.value = null
  originalVideo.value = null
  publishForm.value = {
    title: '',
    cover: '',
    videoUrl: '',
    content: ''
  }

  videoFileName.value = ''
  coverUploadRef.value?.clearFiles()
  videoUploadRef.value?.clearFiles()
  publishFormRef.value?.clearValidate()
}

// 打开发布抽屉；已经打开时保留当前表单，避免重复点击清空内容
const openPublishDrawer = () => {
  if (
    drawerVisible.value ||
    publishBusy.value ||
    isDeleting.value
  ) return

  resetPublishForm()
  drawerVisible.value = true
}

// 关闭投稿抽屉前，清理本次上传但尚未保存的文件
const beforePublishClose = async (done) => {
  if (publishBusy.value) {
    ElMessage.warning('请等待上传或发布完成')
    return
  }

  const cleaned = await cleanupPendingFiles()

  if (!cleaned) {
    ElMessage.warning('部分临时文件清理失败，关闭后仍可能留在云端')
  }

  done()
}
// 封面上传前检查格式和大小
const beforeCoverUpload = (file) => {
  if (publishBusy.value) return false

  if (!['image/jpeg', 'image/png'].includes(file.type)) {
    ElMessage.error('封面只能是 JPG 或 PNG 格式')
    return false
  }

  if (file.size / 1024 / 1024 >= 10) {
    ElMessage.error('封面大小不能超过 10MB')
    return false
  }

  coverUploading.value = true
  return true
}

// 后端上传失败时可能返回文本，因此同时检查业务状态和地址格式
const isUploadSuccess = (result) => {
  return result?.code === 200 &&
    typeof result.data === 'string' &&
    /^https?:\/\//i.test(result.data)
}

// 封面上传成功后更新预览，并清除对应的必填提示
const handleCoverSuccess = (result) => {
  coverUploading.value = false

  if (!isUploadSuccess(result)) {
    ElMessage.error('封面上传失败，未返回有效的文件地址')
    return
  }

  publishForm.value.cover = result.data
  rememberPendingUpload(result.data)
  publishFormRef.value?.clearValidate('cover')
  ElMessage.success('封面上传成功')
}

// 封面请求失败时恢复状态，允许重试
const handleCoverError = () => {
  coverUploading.value = false
  ElMessage.error('封面上传失败，请稍后重试')
}

// 视频大小沿用原项目当前组件的 20MB 限制
const beforeVideoUpload = (file) => {
  if (publishBusy.value) return false

  if (!/\.(mp4|mov|avi)$/i.test(file.name)) {
    ElMessage.error('请上传 mp4、mov 或 avi 格式的视频')
    return false
  }

  if (file.size / 1024 / 1024 >= 20) {
    ElMessage.error('视频大小不能超过 20MB')
    return false
  }

  videoUploading.value = true
  return true
}

// 上传接口只返回视频地址，文件名从上传组件的 file 参数读取
const handleVideoSuccess = (result, file) => {
  videoUploading.value = false

  if (!isUploadSuccess(result)) {
    videoUploadRef.value?.clearFiles()
    ElMessage.error('视频上传失败，未返回有效的文件地址')
    return
  }

  publishForm.value.videoUrl = result.data
  rememberPendingUpload(result.data)
  videoFileName.value = file.name
  publishFormRef.value?.clearValidate('videoUrl')
  ElMessage.success('视频上传成功')
}

// 上传失败时清理文件记录，避免触发“只能上传一个文件”的限制
const handleVideoError = () => {
  videoUploading.value = false
  videoUploadRef.value?.clearFiles()
  ElMessage.error('视频上传失败，请稍后重试')
}


// 移除视频时清理本次表单新上传的文件
const removeUploadedVideo = async () => {
  if (publishBusy.value) return

  const videoUrl = publishForm.value.videoUrl

  publishForm.value.videoUrl = ''
  videoFileName.value = ''
  videoUploadRef.value?.clearFiles()

  const cleaned = await cleanupPendingFile(videoUrl)

  if (!cleaned) {
    ElMessage.warning('视频文件清理失败，关闭抽屉时会再尝试')
  }
}

// 校验表单，再将文件地址和文字资料一起提交
// 发布失败时保留已上传文件，方便用户修改后重试
const submitPublish = async () => {
  if (
    publishBusy.value ||
    isDeleting.value ||
    !publishFormRef.value
  ) return

  try {
    await publishFormRef.value.validate()
  } catch {
    return
  }

  const editing = isEdit.value
  const editingId = currentEditId.value

  isPublishing.value = true

  try {
    const data = { ...publishForm.value }

    const response = editing
      ? await updateVideo({ ...data, id: editingId })
      : await publishVideo(data)

    const result = response.data

    if (result.code !== 200) {
      ElMessage.error(result.message || (editing ? '修改失败' : '发布失败'))
      return
    }

    // 保存成功后清理临时登记；已被数据库引用的文件会被后端保留
    const cleaned = await cleanupPendingFiles()

    if (!cleaned) {
      ElMessage.warning('部分临时文件清理失败，可能仍残留在云端')
    }

    ElMessage.success(editing ? '视频修改成功' : '视频发布成功')
    drawerVisible.value = false

    if (pagination.value.pageNum === 1) {
      await loadVideos()
    } else {
      pagination.value.pageNum = 1
    }
  } catch (error) {
    ElMessage.error(
      error.response?.data?.message ||
      (editing ? '修改失败，请稍后重试' : '发布失败，请稍后重试')
    )
  } finally {
    isPublishing.value = false
  }
}



// 将原视频资料填入表单，也用于重置编辑中的修改
const restoreEditForm = () => {
  if (!originalVideo.value) return

  // 创建新对象，让表单与备份各自独立
  publishForm.value = { ...originalVideo.value }

  videoFileName.value = publishForm.value.videoUrl ? '当前视频文件' : ''
  coverUploadRef.value?.clearFiles()
  videoUploadRef.value?.clearFiles()
  publishFormRef.value?.clearValidate()
}

// 编辑模式恢复原资料，发布模式清空表单
const resetEditorForm = () => {
  if (publishBusy.value) return

  if (isEdit.value) {
    restoreEditForm()
  } else {
    resetPublishForm()
  }
}

// 打开编辑抽屉，直接使用列表中已有的视频资料
const openEditDrawer = (video) => {
  if (publishBusy.value || isDeleting.value) return

  // 先清理上次操作留下的表单状态
  resetPublishForm()

  isEdit.value = true
  currentEditId.value = video.id

  // 只保存表单真正需要的字段
  originalVideo.value = {
    title: video.title || '',
    cover: video.cover || '',
    videoUrl: video.videoUrl || '',
    content: video.content || ''
  }

  restoreEditForm()
  drawerVisible.value = true
}

// 删除前先确认，取消操作时不发送请求
const handleDeleteVideo = async (video) => {
  if (isDeleting.value || publishBusy.value) return

  isDeleting.value = true

  try {
    // 将确认与请求分开处理，避免把请求失败误认为取消删除
    try {
      await ElMessageBox.confirm(
        `确定要删除视频“${video.title}”吗？`,
        '删除视频',
        {
          confirmButtonText: '确定删除',
          cancelButtonText: '取消',
          type: 'warning'
        }
      )
    } catch {
      return
    }

    const response = await deleteVideo(video.id)
    const result = response.data

    if (result.code !== 200) {
      ElMessage.error(result.message || '删除失败')
      return
    }

    ElMessage.success('视频已删除')

    // 删除最后一页的最后一条时，回到仍然存在的页码
    const remainingTotal = Math.max(0, pagination.value.total - 1)
    const lastPage = Math.max(
      1,
      Math.ceil(remainingTotal / pagination.value.pageSize)
    )
    const targetPage = Math.min(pagination.value.pageNum, lastPage)

    if (targetPage !== pagination.value.pageNum) {
      // 页码变化后，已有 watch 会重新加载列表
      pagination.value.pageNum = targetPage
    } else {
      await loadVideos()
    }
  } catch (error) {
    ElMessage.error(
      error.response?.data?.message || '删除失败，请稍后重试'
    )
  } finally {
    isDeleting.value = false
  }
}

// 接收下拉菜单传来的操作类型和视频对象
const handleVideoCommand = ({ type, video }) => {
  if (isDeleting.value || publishBusy.value) return

  if (type === 'edit') {
    openEditDrawer(video)
  } else if (type === 'delete') {
    handleDeleteVideo(video)
  }
}
// script setup 中的方法默认不对父组件开放
// 这里只开放打开发布抽屉的方法
defineExpose({
  openPublishDrawer
})
</script>



<style scoped>
.video-content {
  width: 100%;
}

/* 加载和空状态占据稳定的内容高度 */
.loading-state {
  min-height: 300px;
  padding: 20px;
}

.empty-state {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 300px;
}

/* 与原项目一致，视频卡片纵向排列 */
.video-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 10px;
}

/* 每张卡片内部横向排列封面和文字 */
.video-card {
  display: flex;
  height: 120px;
  overflow: hidden;
  border: 1px solid #e3e5e7;
  border-radius: 4px;
  background: #fff;
  transition:
    transform 0.2s,
    box-shadow 0.2s;
}

.video-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgb(0 0 0 / 10%);
}

/* 封面固定宽度，防止被右侧文字挤压 */
.video-cover-wrap {
  flex-shrink: 0;
  width: 200px;
  height: 120px;
  background: #f1f2f3;
}

.video-cover {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

/* min-width: 0 允许长标题在 flex 布局中正常截断 */
.video-info {
  display: flex;
  flex: 1;
  flex-direction: column;
  justify-content: space-between;
  min-width: 0;
  padding: 12px 16px;
}

.video-title {
  display: -webkit-box;
  margin: 0;
  overflow: hidden;
  color: #18191c;
  font-size: 16px;
  font-weight: bold;
  line-height: 1.4;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.video-description {
  margin: 8px 0;
  overflow: hidden;
  color: #61666d;
  font-size: 14px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.video-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 16px;
  color: #9499a0;
  font-size: 12px;
}

/* 分页沿用原项目的居中布局 */
.pagination-container {
  display: flex;
  justify-content: center;
  margin-top: 20px;
  padding: 10px 0;
}

/* 重试按钮使用项目中的粉色主题 */
:deep(.el-button--primary) {
  background: #fb7299;
  border-color: #fb7299;
}

:deep(.el-button--primary:hover) {
  background: #fc8bab;
  border-color: #fc8bab;
}

/* 发布按钮与原项目一样靠右排列 */
.button-container {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 20px;
}

/* 封面使用带虚线边框的方形上传区域 */
.cover-uploader :deep(.el-upload) {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 148px;
  height: 148px;
  overflow: hidden;
  border: 1px dashed #d9d9d9;
  border-radius: 6px;
  cursor: pointer;
}

.cover-uploader :deep(.el-upload:hover) {
  border-color: #fb7299;
}

.cover-preview {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cover-plus {
  color: #8c939d;
  font-size: 28px;
}

.upload-status {
  width: 100%;
  margin: 8px 0 0;
  color: #61666d;
  font-size: 13px;
}

/* 视频上传区域占满表单剩余宽度 */
.video-upload-area,
.video-uploader,
.video-uploader :deep(.el-upload) {
  width: 100%;
}

.video-upload-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: 100%;
  min-height: 150px;
  padding: 16px;
  border: 1px dashed #d9d9d9;
  border-radius: 6px;
}

.video-upload-box:hover {
  border-color: #fb7299;
}

.upload-icon {
  margin-bottom: 8px;
  color: #8c939d;
  font-size: 28px;
}

.upload-text {
  margin-bottom: 4px;
  color: #606266;
  font-size: 14px;
}

.upload-tip {
  color: #909399;
  font-size: 12px;
}

/* 文件上传成功后的状态 */
.video-preview {
  display: flex;
  align-items: center;
  gap: 8px;
  max-width: 100%;
}

.success-icon {
  flex-shrink: 0;
  color: #67c23a;
  font-size: 20px;
}

.file-name {
  overflow-wrap: anywhere;
  color: #606266;
  font-size: 14px;
}

.video-upload-area > .el-button {
  margin-top: 8px;
}

/* 为右上角操作按钮提供定位容器 */
.video-info {
  position: relative;
}

/* 标题右侧留出菜单按钮的位置 */
.video-title {
  padding-right: 36px;
}

/* 菜单位于卡片右上方，与原项目位置一致 */
.video-actions {
  position: absolute;
  top: 8px;
  right: 8px;
  z-index: 1;
}

.action-button {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: #666;
  font-size: 18px;
  cursor: pointer;
}

.action-button:hover {
  background: #f5f5f5;
  color: #fb7299;
}

.action-button:disabled {
  cursor: default;
  opacity: 0.5;
}

.action-button:focus-visible {
  outline: 2px solid #fb7299;
}


</style>