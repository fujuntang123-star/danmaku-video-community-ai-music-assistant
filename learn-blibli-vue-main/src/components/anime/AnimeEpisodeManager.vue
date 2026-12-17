<template>
  <div class="episode-manager">
    <!-- 通知父组件返回番剧列表 -->
    <div class="page-header">
      <el-button @click="emit('update')">
        <el-icon><Back /></el-icon>
        返回列表
      </el-button>
    </div>

    <!-- 查询期间显示占位，避免先闪出空白资料 -->
    <el-skeleton v-if="loading" :rows="8" animated />

    <!-- 查询失败时保留返回和重试入口 -->
    <div v-else-if="errorMessage" class="error-state">
      <el-empty :description="errorMessage">
        <el-button type="primary" @click="loadAnimeDetail">
          重新加载
        </el-button>
      </el-empty>
    </div>

    <template v-else>
      <!-- 原项目的番剧基本信息卡片 -->
      <div class="anime-info-card">
                <!-- 与原项目一致，按钮放在资料卡片右上角 -->
        <div class="edit-button">
          <el-button type="primary" @click="showEditAnimeDialog">
            <el-icon><Edit /></el-icon>
            编辑信息
          </el-button>
        </div>
        <div class="cover-section">
          <el-image
            :src="animeInfo.coverImage"
            fit="cover"
            class="cover-image"
            :preview-src-list="
              animeInfo.coverImage ? [animeInfo.coverImage] : []
            "
            preview-teleported
          >
            <template #error>
              <div class="image-placeholder">
                <el-icon><Picture /></el-icon>
              </div>
            </template>
          </el-image>
        </div>

        <div class="info-section">
          <h2 class="title">{{ animeInfo.title }}</h2>

          <div class="meta-info">
            <el-tag :type="statusInfo.type" size="small">
              {{ statusInfo.label }}
            </el-tag>

            <span>
              首播：{{ animeInfo.releaseDate || '日期待定' }}
            </span>

            <!-- 总集数使用实际返回的剧集数量 -->
            <span>总集数：{{ animeInfo.episodes.length }}</span>
          </div>

          <p class="description">
            {{ animeInfo.description || '暂无简介' }}
          </p>
        </div>
      </div>

      <!-- 原项目的剧集表格区域 -->
      <div class="episodes-section">
                <div class="section-header">
          <h3>剧集列表</h3>

          <!-- 原项目的添加入口，放在剧集列表标题右侧 -->
          <el-button type="primary" @click="showAddEpisodeDialog">
            <el-icon><Plus /></el-icon>
            添加剧集
          </el-button>
        </div>

        <el-table
          :data="animeInfo.episodes"
          row-key="episodeId"
          empty-text="暂无剧集"
          style="width: 100%"
        >
          <el-table-column label="集数" width="100" align="center">
            <template #default="{ row }">
              <span class="episode-number">
                第{{ row.episodeNumber }}集
              </span>
            </template>
          </el-table-column>

          <el-table-column
            prop="episodeTitle"
            label="标题"
            min-width="200"
            show-overflow-tooltip
          />

          <el-table-column label="时长" width="120" align="center">
            <template #default="{ row }">
              {{
                row.duration == null
                  ? '未填写'
                  : `${row.duration}分钟`
              }}
            </template>
          </el-table-column>

          <!-- 原项目这一列读取的是后端的 airDate -->
          <el-table-column label="上传时间" width="180">
            <template #default="{ row }">
              {{ formatDate(row.airDate) }}
            </template>
          </el-table-column>
                    <!-- 原项目的剧集操作列，本次先接入视频预览 -->
          <el-table-column
            label="操作"
            width="150"
            align="center"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="action-buttons">
                <el-tooltip content="预览视频" placement="top">
                  <el-button
                    class="action-btn"
                    type="primary"
                    link
                    aria-label="预览这集视频"
                    @click="previewEpisode(row)"
                  >
                    <el-icon><VideoPlay /></el-icon>
                  </el-button>
                </el-tooltip>
                                <!-- 将当前行传给编辑函数，回填对应剧集的资料 -->
                <el-tooltip content="编辑剧集" placement="top">
                  <el-button
                    class="action-btn"
                    type="primary"
                    link
                    aria-label="编辑这集资料"
                    @click="editEpisode(row)"
                  >
                    <el-icon><Edit /></el-icon>
                  </el-button>
                </el-tooltip>
                                <!-- 删除入口，确认后暂时提示接口待补全 -->
                <el-tooltip content="删除剧集" placement="top">
                  <el-button
                    class="action-btn"
                    type="danger"
                    link
                    aria-label="删除这集"
                    :disabled="deleteConfirmVisible"
                    @click="deleteEpisode(row)"
                  >
                    <el-icon><Delete /></el-icon>
                  </el-button>
                </el-tooltip>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </template>
        <!-- 编辑番剧信息，宽度与原项目保持一致 -->
    <el-dialog
      v-model="animeDialogVisible"
      title="编辑番剧信息"
      width="50%"
      destroy-on-close
      :close-on-click-modal="false"
      :close-on-press-escape="!editBusy"
      :show-close="!editBusy"
      :before-close="handleEditClose"
    >
      <el-form
        :model="animeForm"
        label-width="80px"
        :disabled="saving"
      >
        <el-form-item label="封面" required>
          <div>
            <!-- 封面上传成功后，返回的新地址保存到编辑表单 -->
            <el-upload
              class="cover-uploader"
              action="/api/file/uploadImage"
              name="image"
              accept="image/*"
              :show-file-list="false"
              :headers="uploadHeaders"
              :disabled="editBusy"
              :before-upload="beforeCoverUpload"
              :on-success="handleCoverSuccess"
              :on-error="handleCoverError"
            >
              <img
                v-if="animeForm.coverImage"
                :src="animeForm.coverImage"
                class="uploaded-cover"
                alt="番剧封面预览"
              />

              <el-icon v-else class="upload-icon">
                <Plus />
              </el-icon>
            </el-upload>

            <p class="upload-tip">
              {{ coverUploading ? '封面上传中，请稍候……' : '点击更换封面' }}
            </p>
          </div>
        </el-form-item>

        <el-form-item label="标题" required>
          <el-input
            v-model="animeForm.title"
            placeholder="请输入番剧标题"
          />
        </el-form-item>

        <el-form-item label="简介">
          <el-input
            v-model="animeForm.description"
            type="textarea"
            :rows="4"
            placeholder="请输入番剧简介"
          />
        </el-form-item>

        <el-form-item label="首播时间">
          <!-- 原项目的编辑表单没有禁止选择未来日期 -->
          <el-date-picker
            v-model="animeForm.releaseDate"
            type="date"
            placeholder="选择首播日期"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
            style="width: 100%"
          />
        </el-form-item>

        <el-form-item label="状态" required>
          <el-select
            v-model="animeForm.status"
            placeholder="请选择番剧状态"
            style="width: 100%"
          >
            <el-option
              v-for="item in statusOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button
          :disabled="editBusy"
          @click="cancelEditDialog"
        >
          取消
        </el-button>

        <el-button
          type="primary"
          :loading="saving"
          :disabled="coverUploading"
          @click="submitAnimeForm"
        >
          确定
        </el-button>
      </template>
    </el-dialog>
        <!-- 添加剧集，沿用原项目50%的对话框宽度 -->
    <el-dialog
      v-model="episodeDialogVisible"
      :title="isEditingEpisode ? '编辑剧集' : '添加剧集'"
      width="50%"
      destroy-on-close
      :close-on-click-modal="false"
      :close-on-press-escape="!episodeBusy"
      :show-close="!episodeBusy"
      :before-close="handleEpisodeDialogClose"
    >
            <el-form
        :model="episodeForm"
        label-width="80px"
        :disabled="episodeBusy"
      >
        <el-form-item label="集数" required>
          <!-- 选项值使用数字，后续提交给后端的 episodeNumber -->
          <el-select
            v-model="episodeForm.number"
            placeholder="请选择集数"
            filterable
            style="width: 100%"
          >
            <el-option
              v-for="number in availableEpisodeNumbers"
              :key="number"
              :label="`第${number}集`"
              :value="number"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="标题" required>
          <!-- 原项目的剧集标题最多50个字符 -->
          <el-input
            v-model="episodeForm.title"
            placeholder="请输入剧集标题"
            :maxlength="50"
            show-word-limit
          />
        </el-form-item>

        <el-form-item label="封面" required>
          <div>
            <!-- 这是单集封面，与番剧本身的封面分开保存 -->
            <el-upload
              class="episode-cover-uploader"
              action="/api/file/uploadImage"
              name="image"
              accept="image/*"
              :show-file-list="false"
              :headers="uploadHeaders"
              :disabled="episodeBusy"
              :before-upload="beforeEpisodeCoverUpload"
              :on-success="handleEpisodeCoverSuccess"
              :on-error="handleEpisodeCoverError"
            >
              <img
                v-if="episodeForm.episodeImage"
                :src="episodeForm.episodeImage"
                class="episode-cover-preview"
                alt="剧集封面预览"
              />

              <div v-else class="episode-cover-placeholder">
                <el-icon><Plus /></el-icon>
                <span>点击上传封面</span>
              </div>
            </el-upload>

            <p class="upload-tip">
              {{
                episodeCoverUploading
                  ? '剧集封面上传中，请稍候……'
                  : '点击上传或更换剧集封面'
              }}
            </p>
          </div>
        </el-form-item>
                <el-form-item label="视频" required>
          <div class="video-upload-container">
            <!-- 尚未选择文件时显示选择入口 -->
            <button
              v-if="!selectedFile && !episodeForm.videoUrl"
              type="button"
              class="upload-area"
              :disabled="episodeBusy"
              @click="triggerFileSelect"
            >
              <el-icon class="upload-icon"><Upload /></el-icon>
              <div>选择视频文件</div>
              <div class="upload-tip">
                支持 MP4、WebM 格式，最大500MB
              </div>
            </button>

            <!-- 选择后展示文件信息，用户手动点击上传 -->
            <div v-else class="file-selected">
              <div class="file-info">
                <el-icon><Document /></el-icon>

                                <!-- 编辑时可能只有服务器视频地址，没有本地 File 对象 -->
                <span
                  class="file-name"
                  :title="selectedFile?.name || episodeForm.videoName"
                >
                  {{ selectedFile?.name || episodeForm.videoName }}
                </span>

                <!-- 只有本地文件才知道文件大小 -->
                <span v-if="selectedFile" class="file-size">
                  {{ formatFileSize(selectedFile.size) }}
                </span>
              </div>

              <div class="file-actions">
                <el-tag v-if="episodeForm.videoUrl" type="success">
                  已上传
                </el-tag>

                <el-button
                  v-else
                  type="primary"
                  link
                  :disabled="episodeBusy"
                  @click="uploadVideo"
                >
                  <el-icon><Upload /></el-icon>
                  上传
                </el-button>

                <el-button
                  type="danger"
                  link
                  :disabled="episodeBusy"
                  @click="removeSelectedFile"
                >
                  <el-icon><Delete /></el-icon>
                  移除
                </el-button>
              </div>
            </div>

            <!-- 正在上传，或上传成功后，展示进度 -->
            <div
              v-if="videoUploading || episodeForm.videoUrl"
              class="upload-progress"
            >
              <el-progress
                :percentage="uploadProgress"
                :status="episodeForm.videoUrl ? 'success' : undefined"
              />

              <div v-if="videoUploading" class="progress-info">
                <span>
                  {{ formatFileSize(uploadedSize) }} /
                  {{ formatFileSize(selectedFile?.size || 0) }}
                </span>

                <span>{{ uploadSpeed }} MB/s</span>
              </div>

              <p
                v-if="videoUploading && uploadProgress === 99"
                class="upload-tip"
              >
                等待服务器处理完成……
              </p>
            </div>

            <!-- 由上方可见按钮触发这个文件选择框 -->
            <input
              ref="fileInput"
              type="file"
              accept=".mp4,.webm,video/mp4,video/webm"
              hidden
              :disabled="episodeBusy"
              @change="handleFileSelect"
            />
          </div>
        </el-form-item>
      </el-form>

            <template #footer>
        <el-button
          :disabled="episodeBusy"
          @click="cancelEpisodeDialog"
        >
          取消
        </el-button>

        <!-- 上传成功取得视频地址后，才允许提交剧集 -->
        <el-button
          type="primary"
          :loading="episodeSubmitting"
          :disabled="
            !episodeForm.videoUrl ||
            episodeCoverUploading ||
            videoUploading
          "
          @click="submitEpisodeForm"
        >
          {{ isEditingEpisode ? '保存修改' : '确定' }}
        </el-button>
      </template>
    </el-dialog>
        <!-- 原项目的视频预览窗口，宽度为页面的60% -->
    <el-dialog
      v-model="previewDialogVisible"
      :title="previewEpisodeTitle"
      width="60%"
      destroy-on-close
      :close-on-click-modal="false"
      @close="stopPreview"
      @closed="handlePreviewClose"
    >
      <div class="preview-container">
        <!-- 关闭时移除播放器，重新打开时创建新的播放器 -->
        <video
          v-if="previewDialogVisible && previewUrl"
          ref="previewVideoRef"
          :key="previewUrl"
          :src="previewUrl"
          :poster="previewPoster"
          class="preview-video"
          controls
          autoplay
          playsinline
          @error="handlePreviewError"
        >
          您的浏览器不支持 HTML5 视频播放。
        </video>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import {
  Back,
  Picture,
  Edit,
  Plus,
  Upload,
  Document,
  Delete,
  VideoPlay
} from '@element-plus/icons-vue'


import dayjs from 'dayjs'
import {
  getAnimeDetail,
  updateAnime,
  uploadAnimeVideo,
  addAnimeEpisode,
  updateAnimeEpisode,
  deleteAnimeEpisode
} from '../../api/anime.js'

import { cleanupPendingUpload } from '../../api/userVideo.js'
// ElMessage 显示提示，ElMessageBox 显示操作确认窗口
import { ElMessage, ElMessageBox } from 'element-plus'


import { useTokenStore } from '../../stores/token.js'

// 父组件传入当前选中的番剧编号
const props = defineProps({
  animeId: {
    type: [String, Number],
    required: true
  }
})

// 沿用原项目的 update 事件，通知父组件返回列表
const emit = defineEmits(['update'])

// 保存番剧资料和剧集，episodes 始终保持为数组
const animeInfo = ref({
  title: '',
  coverImage: '',
  description: '',
  releaseDate: '',
  status: '',
  episodes: []
})

const loading = ref(false)
const errorMessage = ref('')

// 防止较早的请求覆盖后来选中的番剧
let latestRequestId = 0

// 根据父组件传入的编号，获取番剧资料及剧集列表
const loadAnimeDetail = async () => {
  const requestId = ++latestRequestId

  loading.value = true
  errorMessage.value = ''

  try {
    const response = await getAnimeDetail(props.animeId)

    if (requestId !== latestRequestId) return

    // 我们的 request 保留 Axios 响应，因此先取 response.data
    const result = response.data

    if (result.code !== 200) {
      throw new Error(result.message || '获取番剧详情失败')
    }

    if (!result.data || typeof result.data !== 'object') {
      throw new Error('番剧详情返回格式异常')
    }

    // 没有剧集时，后端可能返回 null，统一转换为空数组
    animeInfo.value = {
      ...result.data,
      episodes: Array.isArray(result.data.episodes)
        ? result.data.episodes
        : []
    }
  } catch (error) {
    if (requestId !== latestRequestId) return

    errorMessage.value =
      error.response?.data?.message ||
      error.message ||
      '获取番剧详情失败'
  } finally {
    if (requestId === latestRequestId) {
      loading.value = false
    }
  }
}

// 根据后端保存的状态，生成中文标签和颜色
const statusInfo = computed(() => {
  const statuses = {
    ongoing: { label: '连载中', type: 'success' },
    completed: { label: '已完结', type: 'info' },
    upcoming: { label: '即将上映', type: 'warning' },
    hiatus: { label: '暂停', type: 'danger' }
  }

  return statuses[animeInfo.value.status] || {
    label: '未知状态',
    type: 'info'
  }
})

// 格式化日期；缺失或无效日期不显示 Invalid Date
const formatDate = (value) => {
  if (!value) return '未填写'

  const date = dayjs(value)

  return date.isValid()
    ? date.format('YYYY-MM-DD HH:mm')
    : '日期异常'
}
// 封面上传需要携带当前登录令牌
const tokenStore = useTokenStore()

// 对话框和请求状态
const animeDialogVisible = ref(false)
const coverUploading = ref(false)
const saving = ref(false)

// 上传或保存期间，阻止关闭对话框和重复提交
const editBusy = computed(() => {
  return coverUploading.value || saving.value
})

// el-upload 不经过 request 拦截器，需要单独设置请求头
const uploadHeaders = computed(() => ({
  Authorization: tokenStore.token
}))

// 只登记本组件中新上传的文件，不登记数据库里已有的地址
const pendingUploadUrls = new Set()

const rememberPendingUpload = (url) => {
  pendingUploadUrls.add(url)
}

// 后端会检查文件是否已被数据库引用；引用中的文件只清除临时标记
const cleanupPendingFile = async (url) => {
  if (!pendingUploadUrls.has(url)) return true

  try {
    const response = await cleanupPendingUpload(url)

    if (response.data.code !== 200) {
      throw new Error(response.data.message || '临时文件清理失败')
    }

    pendingUploadUrls.delete(url)
    return true
  } catch (error) {
    console.warn('清理剧集临时文件失败：', error)
    return false
  }
}

const cleanupPendingFiles = async () => {
  const results = await Promise.all(
    [...pendingUploadUrls].map(cleanupPendingFile)
  )

  return results.every(Boolean)
}

const cleanupPendingFilesWithWarning = async () => {
  const cleaned = await cleanupPendingFiles()

  if (!cleaned) {
    ElMessage.warning('部分临时文件清理失败，可能仍残留在云端')
  }
}


// 编辑表单独立于页面资料
// 修改表单不会立即改变页面，取消时也不会影响已有资料
const animeForm = ref({
  title: '',
  coverImage: '',
  description: '',
  releaseDate: '',
  status: ''
})

// 保留新增表单支持的四种状态，确保已有状态可以正常回显
// 编辑时提交的状态值，与数据库枚举保持一致
const statusOptions = [
  { label: '连载中', value: 'ongoing' },
  { label: '已完结', value: 'completed' },
  { label: '暂停', value: 'hiatus' }
]

// 打开窗口时，把当前番剧资料复制到编辑表单
const showEditAnimeDialog = () => {
  if (
    loading.value ||
    errorMessage.value ||
    editBusy.value ||
    animeDialogVisible.value
  ) {
    return
  }

  animeForm.value = {
    title: animeInfo.value.title || '',
    coverImage: animeInfo.value.coverImage || '',
    description: animeInfo.value.description || '',
    releaseDate: animeInfo.value.releaseDate || '',
    status: animeInfo.value.status || ''
  }

  animeDialogVisible.value = true
}

// 图片上传前检查类型，通过后进入上传状态
const beforeCoverUpload = (file) => {
  if (editBusy.value) return false

  if (!file.type.startsWith('image/')) {
    ElMessage.warning('请选择图片文件')
    return false
  }

  coverUploading.value = true
  return true
}

// 上传成功只更新编辑表单，点击“确定”后才保存番剧资料
const handleCoverSuccess = (result) => {
  coverUploading.value = false

  // 上传回调直接收到后端 JSON，不是 Axios 响应对象
  if (
    result?.code !== 200 ||
    typeof result.data !== 'string' ||
    !/^https?:\/\//i.test(result.data)
  ) {
    ElMessage.error(
      result?.code !== 200
        ? result?.message || '封面上传失败'
        : '上传接口未返回有效的图片地址'
    )
    return
  }

animeForm.value.coverImage = result.data
rememberPendingUpload(result.data)
ElMessage.success('封面上传成功')
}

// 上传请求失败时，恢复可操作状态
const handleCoverError = () => {
  coverUploading.value = false
  ElMessage.error('封面上传失败，请稍后重试')
}

const handleEditClose = async (done) => {
  if (editBusy.value) return

  await cleanupPendingFilesWithWarning()
  done()
}

// 点击取消时也清理本次上传但尚未保存的文件
const cancelEditDialog = async () => {
  if (editBusy.value) return

  await cleanupPendingFilesWithWarning()
  animeDialogVisible.value = false
}
// 验证表单，提交修改，再重新获取服务器中的最新资料
const submitAnimeForm = async () => {
  if (editBusy.value) return

  const title = animeForm.value.title.trim()

  if (!title) {
    ElMessage.warning('请输入番剧标题')
    return
  }

  if (!animeForm.value.coverImage) {
    ElMessage.warning('请上传番剧封面')
    return
  }

  if (!statusOptions.some(item => item.value === animeForm.value.status)) {
    ElMessage.warning('请选择番剧状态')
    return
  }

  saving.value = true

  try {
    const response = await updateAnime(props.animeId, {
      title,
      coverImage: animeForm.value.coverImage,
      description: animeForm.value.description.trim(),
      releaseDate: animeForm.value.releaseDate || null,
      status: animeForm.value.status
    })

    const result = response.data

    // 检查业务结果，不能仅根据 HTTP 请求成功就显示保存成功
    if (result.code !== 200) {
      throw new Error(result.message || '更新番剧失败')
    }

    await cleanupPendingFilesWithWarning()
animeDialogVisible.value = false
ElMessage.success('更新成功')

    // 重新查询，让资料卡和剧集列表显示服务器中的最新数据
    await loadAnimeDetail()
  } catch (error) {
    ElMessage.error(
      error.response?.data?.message ||
      error.message ||
      '更新番剧失败，请稍后重试'
    )
  } finally {
    saving.value = false
  }
}

// 添加剧集对话框，与上面的“编辑番剧信息”对话框分开控制
const episodeDialogVisible = ref(false)

// null 表示添加模式；有编号时表示正在编辑这条剧集
const editingEpisodeId = ref(null)

// 根据是否存在剧集编号，判断弹窗当前的用途
const isEditingEpisode = computed(() => {
  return editingEpisodeId.value !== null
})

// 当前步骤先记录剧集封面的上传状态
const episodeCoverUploading = ref(false)


// 隐藏的文件选择框，以及用户选择的视频文件
const fileInput = ref(null)
const selectedFile = ref(null)

// 视频上传和剧集提交是两个独立过程
const videoUploading = ref(false)
const episodeSubmitting = ref(false)

// 上传进度、已上传字节数和平均上传速度
const uploadProgress = ref(0)
const uploadedSize = ref(0)
const uploadSpeed = ref('0.00')

// 封面上传、视频上传、提交期间，统一锁定相关操作
const episodeBusy = computed(() => {
  return (
    episodeCoverUploading.value ||
    videoUploading.value ||
    episodeSubmitting.value
  )
})

// 保存当前视频上传的控制器，离开页面时可以取消请求
let videoUploadController = null
// 剧集表单
// videoUrl 和 videoName 留给下一步视频上传使用
const episodeForm = ref({
  number: 1,
  title: '',
  episodeImage: '',
  videoUrl: '',
  videoName: ''
})

// 按原项目的方式生成集数选项：
// 已有第1、3集时，可选第2、4集
// 尚无剧集时，只提供第1集
// 添加时排除所有已占用集数
// 编辑时排除其他剧集，但保留当前这集原来的集数
const availableEpisodeNumbers = computed(() => {
  const episodes = animeInfo.value.episodes

  // 上限仍按所有已有剧集计算，额外提供下一集
  const allNumbers = episodes
    .map(episode => Number(episode.episodeNumber))
    .filter(number => Number.isInteger(number) && number > 0)

  const nextNumber = Math.max(0, ...allNumbers) + 1

  const occupiedNumbers = new Set(
    episodes
      .filter(episode => {
        // 添加模式下，所有剧集都算已占用
        if (!isEditingEpisode.value) return true

        // 编辑模式下，当前剧集不占用自己的集数选项
        return String(episode.episodeId) !==
          String(editingEpisodeId.value)
      })
      .map(episode => Number(episode.episodeNumber))
  )



  const numbers = []

  for (let number = 1; number <= nextNumber; number++) {
    if (!occupiedNumbers.has(number)) {
      numbers.push(number)
    }
  }

  return numbers
})

// 打开添加表单，每次都重新初始化，避免残留上次填写的内容
// 打开添加窗口时，清除编辑模式和上次选择的视频
const showAddEpisodeDialog = () => {
  if (
    loading.value ||
    errorMessage.value ||
    editBusy.value ||
    animeDialogVisible.value ||
    episodeDialogVisible.value
  ) {
    return
  }

  removeSelectedFile()

  // 必须先清除编辑编号，再计算添加模式下的可选集数
  editingEpisodeId.value = null

  episodeForm.value = {
    number: availableEpisodeNumbers.value[0] || 1,
    title: '',
    episodeImage: '',
    videoUrl: '',
    videoName: ''
  }

  episodeDialogVisible.value = true
}


// 编辑时，将当前行的剧集资料复制到表单
const editEpisode = (episode) => {
  if (
    episodeBusy.value ||
    editBusy.value ||
    animeDialogVisible.value ||
    episodeDialogVisible.value
  ) {
    return
  }

  if (episode.episodeId == null) {
    ElMessage.warning('当前剧集缺少编号，暂时无法编辑')
    return
  }

  // 清除上一次选择的本地文件和进度
  removeSelectedFile()

  editingEpisodeId.value = episode.episodeId

  episodeForm.value = {
    number: Number(episode.episodeNumber),
    title: episode.episodeTitle || '',
    episodeImage: episode.episodeImage || '',
    videoUrl: episode.episodeVideo || '',
    videoName: `第${episode.episodeNumber}集的视频`
  }

  episodeDialogVisible.value = true
}

// 防止连续点击时打开多个确认窗口
const deleteConfirmVisible = ref(false)

// 原项目的删除入口，实际删除请求留到后端阶段补全
const deleteEpisode = async (episode) => {
  if (
    deleteConfirmVisible.value ||
    episodeBusy.value ||
    editBusy.value
  ) {
    return
  }

  if (episode.episodeId == null) {
    ElMessage.warning('当前剧集缺少编号，暂时无法删除')
    return
  }

  deleteConfirmVisible.value = true

  try {
    // 把集数和标题放进提示，方便确认操作对象
    await ElMessageBox.confirm(
      `确定删除第${episode.episodeNumber}集「${
    episode.episodeTitle || '未命名剧集'
  }」吗？不再被其他内容引用的本项目云文件也会清理。`,
      '删除剧集',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )

    // 向后端发送删除请求
const response = await deleteAnimeEpisode(
  props.animeId,
  episode.episodeId
)
const result = response.data

// 检查业务响应，失败时交给下面的 catch 显示提示
if (result.code !== 200) {
  throw new Error(result.message || '删除剧集失败')
}

// 后端可能报告部分云文件清理失败
if (result.data) {
  ElMessage.warning(result.data)
} else {
  ElMessage.success('剧集已删除')
}

// 重新查询，让剧集表格和总集数显示最新数据
await loadAnimeDetail()
  } catch (error) {
    // 取消和关闭确认窗口属于正常操作
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error('操作失败，请稍后重试')
    }
  } finally {
    deleteConfirmVisible.value = false
  }
}


// 上传前检查图片类型，返回 false 会阻止上传
const beforeEpisodeCoverUpload = (file) => {
  if (episodeBusy.value) return false

  if (!file.type.startsWith('image/')) {
    ElMessage.warning('请选择图片文件')
    return false
  }

  episodeCoverUploading.value = true
  return true
}

// 剧集封面上传成功后，只更新剧集表单中的图片地址
const handleEpisodeCoverSuccess = (result) => {
  episodeCoverUploading.value = false

  // 上传组件直接接收到后端 JSON
  // 同时检查业务状态和图片地址，避免把错误文字当成网址
  if (
    result?.code !== 200 ||
    typeof result.data !== 'string' ||
    !/^https?:\/\//i.test(result.data)
  ) {
    ElMessage.error(
      result?.code !== 200
        ? result?.message || '剧集封面上传失败'
        : '上传接口未返回有效的图片地址'
    )
    return
  }

 episodeForm.value.episodeImage = result.data
rememberPendingUpload(result.data)
ElMessage.success('剧集封面上传成功')
}

// 网络或 HTTP 请求失败时，恢复上传状态
const handleEpisodeCoverError = () => {
  episodeCoverUploading.value = false
  ElMessage.error('剧集封面上传失败，请稍后重试')
}


const handleEpisodeDialogClose = async (done) => {
  if (episodeBusy.value) return

  await cleanupPendingFilesWithWarning()
  done()
}

// 点击取消时也清理本次上传但尚未保存的文件
const cancelEpisodeDialog = async () => {
  if (episodeBusy.value) return

  await cleanupPendingFilesWithWarning()
  episodeDialogVisible.value = false
}
// 将字节数转换为便于阅读的文件大小
const formatFileSize = (bytes) => {
  if (!bytes) return '0 B'

  const units = ['B', 'KB', 'MB', 'GB']
  const index = Math.min(
    Math.floor(Math.log(bytes) / Math.log(1024)),
    units.length - 1
  )

  return `${(bytes / 1024 ** index).toFixed(2)} ${units[index]}`
}

// 点击可见的选择区域，触发隐藏的文件输入框
const triggerFileSelect = () => {
  if (episodeBusy.value) return
  fileInput.value?.click()
}

// 选择文件只保存到前端内存，此时还没有上传
const handleFileSelect = (event) => {
  const file = event.target.files?.[0]

  // 清空输入框，允许下次再次选择同一个文件
  event.target.value = ''

  if (!file || episodeBusy.value) return

  if (!/\.(mp4|webm)$/i.test(file.name)) {
    ElMessage.warning('请选择 MP4 或 WebM 视频')
    return
  }

  if (file.size === 0) {
    ElMessage.warning('视频文件不能为空')
    return
  }

  if (file.size > 500 * 1024 * 1024) {
    ElMessage.warning('视频大小不能超过500MB')
    return
  }

  selectedFile.value = file

  // 更换文件后，清除旧视频地址，防止提交错视频
  episodeForm.value.videoUrl = ''
  episodeForm.value.videoName = ''
  uploadProgress.value = 0
  uploadedSize.value = 0
  uploadSpeed.value = '0.00'
}

const removeSelectedFile = async () => {
  if (episodeBusy.value) return

  const videoUrl = episodeForm.value.videoUrl

  selectedFile.value = null
  episodeForm.value.videoUrl = ''
  episodeForm.value.videoName = ''
  uploadProgress.value = 0
  uploadedSize.value = 0
  uploadSpeed.value = '0.00'

  const cleaned = await cleanupPendingFile(videoUrl)

  if (!cleaned) {
    ElMessage.warning('视频文件清理失败，关闭弹窗时会再次尝试')
  }
}
// 点击“上传”后，才真正发送视频文件
const uploadVideo = async () => {
  if (episodeBusy.value) return

  const file = selectedFile.value

  if (!file) {
    ElMessage.warning('请先选择视频文件')
    return
  }

  videoUploading.value = true
  uploadProgress.value = 0
  uploadedSize.value = 0
  uploadSpeed.value = '0.00'

  const controller = new AbortController()
  videoUploadController = controller
  const startedAt = Date.now()

  try {
    const formData = new FormData()

    // video 必须与后端接收文件的参数名一致
    formData.append('video', file)

    const response = await uploadAnimeVideo(formData, {
      signal: controller.signal,

      // Axios 在上传过程中多次调用此函数
      onUploadProgress: (event) => {
        if (controller.signal.aborted) return

        uploadedSize.value = event.loaded

        const total = event.total || file.size

        // 后端尚未返回结果时，最多显示99%
        // 文件传输完毕不代表服务器已经保存成功
        uploadProgress.value = Math.min(
          99,
          Math.round((event.loaded / total) * 100)
        )

        const elapsedSeconds = Math.max(
          (Date.now() - startedAt) / 1000,
          0.001
        )

        uploadSpeed.value = (
          event.loaded / 1024 / 1024 / elapsedSeconds
        ).toFixed(2)
      }
    })

    if (controller.signal.aborted) return

    const result = response.data

    if (result.code !== 200) {
      throw new Error(result.message || '视频上传失败')
    }

    // 后端可能把错误文字放在 data 中，因此还需检查地址
    if (
      typeof result.data !== 'string' ||
      !/^https?:\/\//i.test(result.data)
    ) {
      throw new Error('上传接口未返回有效的视频地址')
    }

    episodeForm.value.videoUrl = result.data
rememberPendingUpload(result.data)
episodeForm.value.videoName = file.name
    uploadProgress.value = 100

    ElMessage.success('视频上传成功')
  } catch (error) {
    // 离开页面导致的主动取消，不显示上传失败
    if (controller.signal.aborted) return

    uploadProgress.value = 0

    ElMessage.error(
      error.response?.data?.message ||
      error.message ||
      '视频上传失败'
    )
  } finally {
    videoUploading.value = false
    videoUploadController = null
  }
}

// 验证表单，并将剧集资料提交到后端
const submitEpisodeForm = async () => {
  if (episodeBusy.value) return

 

  const number = episodeForm.value.number
  const title = episodeForm.value.title.trim()

  if (!availableEpisodeNumbers.value.includes(number)) {
    ElMessage.warning('请选择可用的集数')
    return
  }

  if (!title || title.length > 50) {
    ElMessage.warning('请输入1至50个字符的剧集标题')
    return
  }

  if (!episodeForm.value.episodeImage) {
    ElMessage.warning('请上传剧集封面')
    return
  }

  if (!episodeForm.value.videoUrl) {
    ElMessage.warning('请先上传剧集视频')
    return
  }

  episodeSubmitting.value = true

  try {
  const episodeData = {
  episodeNumber: number,
  episodeTitle: title,
  episodeImage: episodeForm.value.episodeImage,
  episodeVideo: episodeForm.value.videoUrl
}

// 编辑调用 PUT，新增仍调用已有的 POST
const response = isEditingEpisode.value
  ? await updateAnimeEpisode(
      props.animeId,
      editingEpisodeId.value,
      episodeData
    )
  : await addAnimeEpisode(props.animeId, episodeData)

    const result = response.data

    if (result.code !== 200) {
      throw new Error(result.message || '添加剧集失败')
    }
await cleanupPendingFilesWithWarning()
    episodeDialogVisible.value = false

if (result.data) {
  ElMessage.warning(result.data)
} else {
  ElMessage.success(
    isEditingEpisode.value ? '更新剧集成功' : '添加剧集成功'
  )
}

await loadAnimeDetail()
  } catch (error) {
  ElMessage.error(
    error.response?.data?.message ||
    error.message ||
    (isEditingEpisode.value ? '更新剧集失败' : '添加剧集失败')
  )
}finally {
    episodeSubmitting.value = false
  }
}


// 预览窗口及当前选中剧集的视频、封面和标题
const previewDialogVisible = ref(false)
const previewUrl = ref('')
const previewPoster = ref('')
const previewEpisodeTitle = ref('')

// 获取原生 video 元素，关闭窗口时主动暂停
const previewVideoRef = ref(null)

// 点击某一行的播放按钮，使用这一集自己的视频地址
const previewEpisode = (episode) => {
  if (!episode.episodeVideo) {
    ElMessage.warning('这集暂时没有视频地址')
    return
  }

  previewUrl.value = episode.episodeVideo
  previewPoster.value = episode.episodeImage || ''
  previewEpisodeTitle.value =
    `${animeInfo.value.title}—第${episode.episodeNumber}集—` +
    (episode.episodeTitle || '未命名剧集')

  previewDialogVisible.value = true
}

// 开始关闭弹窗时立即暂停，避免关闭动画期间仍然播放声音
const stopPreview = () => {
  previewVideoRef.value?.pause()
}

// 关闭动画结束后清空资料，下次打开时重新加载对应视频
const handlePreviewClose = () => {
  previewUrl.value = ''
  previewPoster.value = ''
  previewEpisodeTitle.value = ''
}

// 地址失效或视频格式无法播放时，给出明确提示
const handlePreviewError = () => {
  ElMessage.error('视频加载失败，请检查视频地址或格式')
}


// 首次创建组件，以及选中的番剧变化时，查询对应资料
watch(
  () => props.animeId,
  loadAnimeDetail,
  { immediate: true }
)

onBeforeUnmount(() => {
  // 阻止旧详情请求更新已经离开的组件
  latestRequestId++

  // 离开页面时取消未完成的上传，并清理已登记的临时文件
  videoUploadController?.abort()
  void cleanupPendingFiles()
})
</script>

<style scoped>
.episode-manager {
  padding: 20px;
}

.page-header {
  margin-bottom: 20px;
}

/* 沿用原项目的横向资料卡片 */
.anime-info-card {
  position: relative;
  display: flex;
  gap: 24px;
  padding: 20px;
  margin-bottom: 24px;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 12px rgb(0 0 0 / 4%);
}

.cover-section {
  flex-shrink: 0;
}

/* 详情管理页使用原项目的竖版封面尺寸 */
.cover-image {
  display: block;
  width: 200px;
  height: 280px;
  overflow: hidden;
  border-radius: 8px;
}

.image-placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  background: #f5f5f5;
  color: #909399;
  font-size: 28px;
}

.info-section {
  flex: 1;
  min-width: 0;
}

.title {
  margin: 0 0 16px;
  color: #18191c;
  font-size: 24px;
  font-weight: 500;
  overflow-wrap: anywhere;
    /* 给右上角的编辑按钮留出位置 */
  padding-right: 140px;
}

.meta-info {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
  margin-bottom: 16px;
  color: #61666d;
  font-size: 14px;
}

.description {
  margin: 0;
  color: #61666d;
  font-size: 14px;
  line-height: 1.6;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

/* 剧集表格放在独立白色卡片内 */
.episodes-section {
  padding: 20px;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 12px rgb(0 0 0 / 4%);
}

.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 20px;
}

.section-header h3 {
  margin: 0;
}

.episode-number {
  font-weight: 500;
}

:deep(.el-button--primary) {
  border-color: #fb7299;
  background: #fb7299;
}

/* 相对于番剧资料卡片，定位到右上角 */
.edit-button {
  position: absolute;
  top: 20px;
  right: 20px;
}

/* 保留原项目编辑表单中200×280的封面上传尺寸 */
.cover-uploader :deep(.el-upload) {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 200px;
  height: 280px;
  overflow: hidden;
  border: 1px dashed #d9d9d9;
  border-radius: 8px;
  cursor: pointer;
  transition: border-color 0.3s;
}

.cover-uploader :deep(.el-upload:hover) {
  border-color: #fb7299;
}

.uploaded-cover {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.upload-icon {
  color: #8c939d;
  font-size: 28px;
}

.upload-tip {
  margin: 8px 0 0;
  color: #909399;
  font-size: 12px;
}

/* 剧集封面使用横向预览，与番剧资料的竖版封面区分 */
.episode-cover-uploader :deep(.el-upload) {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 240px;
  height: 135px;
  overflow: hidden;
  border: 1px dashed #d9d9d9;
  border-radius: 8px;
  cursor: pointer;
  transition: border-color 0.3s;
}

.episode-cover-uploader :deep(.el-upload:hover) {
  border-color: #fb7299;
}

.episode-cover-preview {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

/* 没有封面时，竖向排列加号和上传说明 */
.episode-cover-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  color: #8c939d;
  font-size: 14px;
}

.episode-cover-placeholder .el-icon {
  font-size: 28px;
}


/* 原项目的视频上传容器 */
.video-upload-container {
  box-sizing: border-box;
  width: 100%;
  padding: 20px;
  border: 1px dashed #dcdfe6;
  border-radius: 8px;
}

/* 初次选择视频的可点击区域 */
.upload-area {
  display: block;
  width: 100%;
  padding: 30px 0;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: #606266;
  font: inherit;
  text-align: center;
  cursor: pointer;
}

.upload-area:hover {
  background: #f5f7fa;
}

.upload-area .upload-icon {
  margin-bottom: 8px;
}

/* 文件信息与操作按钮横向排列 */
.file-selected {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 12px;
  border-radius: 4px;
  background: #f5f7fa;
}

.file-info {
  display: flex;
  align-items: center;
  flex: 1;
  min-width: 0;
  gap: 8px;
}

.file-name {
  overflow: hidden;
  color: #606266;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-size {
  flex-shrink: 0;
  color: #909399;
  font-size: 12px;
}

.file-actions {
  display: flex;
  align-items: center;
  flex-shrink: 0;
  gap: 12px;
}

.upload-progress {
  padding-top: 16px;
}

.progress-info {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin-top: 8px;
  color: #909399;
  font-size: 12px;
}


/* 为后续其他剧集操作保留横向排列结构 */
.action-buttons {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.action-btn {
  padding: 6px;
  border-radius: 4px;
}

.action-btn:hover {
  background: #f5f7fa;
}

.action-btn :deep(.el-icon) {
  font-size: 16px;
}

/* 原项目的黑色预览区域，保持16:9并限制高度 */
.preview-container {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  max-height: 70vh;
  aspect-ratio: 16 / 9;
  overflow: hidden;
  background: #000;
}

/* 完整显示视频，比例不一致时保留黑边 */
.preview-video {
  display: block;
  width: 100%;
  height: 100%;
  max-height: 70vh;
  object-fit: contain;
}

</style>