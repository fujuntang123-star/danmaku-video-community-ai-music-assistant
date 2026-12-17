<template>
  <div class="anime-manage">
    <!-- 顶部操作栏：点击后打开新增番剧表单 -->
    <div class="action-bar">
      <el-button type="primary" @click="showAddAnimeDialog">
        <el-icon><Plus /></el-icon>
        创建新番剧
      </el-button>
    </div>

    <!-- 请求完成前不显示空列表 -->
    <el-skeleton v-if="loading" :rows="6" animated />

    <!-- 查询失败时允许重试 -->
    <div v-else-if="errorMessage" class="empty-state">
      <el-empty :description="errorMessage">
        <el-button type="primary" @click="loadAnimeList">
          重新加载
        </el-button>
      </el-empty>
    </div>

    <!-- 数据库中确实没有番剧时显示 -->
    <el-empty
      v-else-if="total === 0"
      description="暂无番剧"
    />

    <template v-else>
      <!-- 沿用原项目的网格卡片布局 -->
      <div class="anime-grid">
              <article
          v-for="(anime, index) in animeList"
          :key="anime.animeId ?? anime.id ?? `${pageParams.pageNum}-${index}`"
          class="anime-card"
          @click="handleAnimeClick(anime)"
        >   
          <!-- 封面保持原项目列表中的16:9比例 -->
          <div class="cover-wrapper">
            <el-image
              :src="anime.coverImage"
              :alt="anime.title"
              fit="cover"
              class="cover-image"
            >
              <!-- 图片不可用时保留完整卡片布局 -->
              <template #error>
                <div class="image-placeholder">
                  <el-icon><Picture /></el-icon>
                </div>
              </template>
            </el-image>
          </div>

          <div class="anime-info">
            <h3 class="title" :title="anime.title">
              {{ anime.title }}
            </h3>

            <div class="meta">
              <el-tag
                :type="getStatusType(anime.status)"
                size="small"
              >
                {{ getStatusLabel(anime.status) }}
              </el-tag>

              <span class="release-date">
                {{ anime.releaseDate || '日期待定' }} · 首播
              </span>
              <!-- 删除按钮与卡片点击分开，避免点击时打开番剧详情 -->
<div class="anime-actions">
                <el-button
                  type="danger"
                  plain
                  :disabled="deletingAnimeId !== null"
                  :loading="deletingAnimeId === (anime.animeId ?? anime.id)"
                  @click.stop="handleDeleteAnime(anime)"
                >
                  <el-icon><Delete /></el-icon>
                  删除番剧
                </el-button>
              </div>
            </div>

            <p class="description">
              {{ anime.description || '暂无简介' }}
            </p>
          </div>
        </article>
      </div>

      <el-empty
        v-if="animeList.length === 0"
        description="当前页没有番剧，请切换页码"
      />

      <!-- total 是数据库中的总条数，不是当前页数组长度 -->
      <div class="pagination-container">
        <el-pagination
          :current-page="pageParams.pageNum"
          :page-size="pageParams.pageSize"
          :page-sizes="[12, 24, 36, 48]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @update:current-page="handlePageChange"
          @update:page-size="handleSizeChange"
        />
      </div>
    </template>
        <!-- 新增番剧对话框：宽度和字段布局沿用原项目 -->
    <el-dialog
      v-model="animeDialogVisible"
      title="新增番剧"
      width="50%"
      destroy-on-close
      :close-on-click-modal="false"
      :close-on-press-escape="!formBusy"
      :show-close="!formBusy"
      :before-close="handleDialogClose"
    >
      <!-- 提交期间锁定表单，避免请求中的资料被继续修改 -->
      <el-form
        :model="animeForm"
        label-width="80px"
        :disabled="submitting"
      >
        <el-form-item label="封面" required>
          <div>
            <!-- name 必须是 image，与后端接收参数名称对应 -->
            <el-upload
              class="cover-uploader"
              action="/api/file/uploadImage"
              name="image"
              accept="image/*"
              :show-file-list="false"
              :headers="uploadHeaders"
              :disabled="formBusy"
              :before-upload="beforeCoverUpload"
              :on-success="handleCoverSuccess"
              :on-error="handleCoverError"
            >
              <!-- 上传成功后，以返回的地址预览图片 -->
              <img
                v-if="animeForm.coverImage"
                :src="animeForm.coverImage"
                class="uploaded-cover"
                alt="番剧封面预览"
              />

              <!-- 尚未上传时显示加号 -->
              <el-icon v-else class="upload-icon">
                <Plus />
              </el-icon>
            </el-upload>

            <p class="upload-tip">
              {{ coverUploading ? '封面上传中，请稍候……' : '点击上传或更换封面' }}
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
          <!-- value-format 保证提交的是日期字符串，而非 Date 对象 -->
          <el-date-picker
            v-model="animeForm.releaseDate"
            type="date"
            placeholder="选择首播日期"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
            :disabled-date="disabledDate"
            style="width: 100%"
          />
        </el-form-item>

        <el-form-item label="状态">
          <el-select v-model="animeForm.status" style="width: 100%">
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
          :disabled="formBusy"
          @click="cancelAnimeDialog"
        >
          取消
        </el-button>

        <el-button
          type="primary"
          :loading="submitting"
          :disabled="coverUploading"
          @click="submitAnimeForm"
        >
          确定
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>


<script setup>
import { computed, ref, watch } from 'vue'
import { useTokenStore } from '../stores/token.js'
import { Picture, Plus, Delete } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getAnimeList, addAnime, deleteAnime } from '../api/anime.js'
import { cleanupPendingUpload } from '../api/userVideo.js'
// 保存当前页番剧和总条数
const animeList = ref([])
const total = ref(0)

// 每页条数与原项目的分页选项保持一致
const pageParams = ref({
  pageNum: 1,
  pageSize: 12
})

// 区分加载、错误和没有数据
const loading = ref(false)
const errorMessage = ref('')

// 避免快速翻页时，旧请求覆盖新页的数据
let latestRequestId = 0

// 根据当前页码和每页数量查询番剧
const loadAnimeList = async () => {
  const requestId = ++latestRequestId

  loading.value = true
  errorMessage.value = ''

  try {
    const response = await getAnimeList(pageParams.value)

    if (requestId !== latestRequestId) return

    const result = response.data

    if (result.code !== 200) {
      throw new Error(result.message || '获取番剧列表失败')
    }

    // 列表接口与视频管理一样，返回 items 和 total
    if (!result.data || !Array.isArray(result.data.items)) {
      throw new Error('番剧列表返回格式异常')
    }

    animeList.value = result.data.items
    total.value = Number(result.data.total) || 0
  } catch (error) {
    if (requestId !== latestRequestId) return

    errorMessage.value =
      error.response?.data?.message ||
      error.message ||
      '获取番剧列表失败'
  } finally {
    if (requestId === latestRequestId) {
      loading.value = false
    }
  }
}

// 取消新增时，清理尚未保存的番剧封面
const cancelAnimeDialog = async () => {
  if (formBusy.value) return

  const cleaned = await cleanupPendingAnimeCovers()

  if (!cleaned) {
    ElMessage.warning('部分番剧封面清理失败，可能仍残留在云端')
  }

  animeDialogVisible.value = false
}

// 页码变化后，由下面的 watch 发起请求
const handlePageChange = (pageNum) => {
  pageParams.value.pageNum = pageNum
}

// 每页数量变化时回到第一页
const handleSizeChange = (pageSize) => {
  pageParams.value.pageSize = pageSize
  pageParams.value.pageNum = 1
}

// 首次进入和分页变化时统一加载数据
watch(
  () => [pageParams.value.pageNum, pageParams.value.pageSize],
  loadAnimeList,
  { immediate: true }
)

// 后端保存英文状态，界面展示中文名称
const getStatusLabel = (status) => {
  const labels = {
    ongoing: '连载中',
    completed: '已完结',
    upcoming: '即将上映',
    hiatus: '暂停'
  }

  return labels[status] || '未知状态'
}

// 不同状态使用不同颜色的标签
const getStatusType = (status) => {
  const types = {
    ongoing: 'success',
    completed: 'info',
    upcoming: 'warning',
    hiatus: 'danger'
  }

  return types[status] || 'info'
}

// 读取登录令牌，封面上传组件需要单独设置请求头
const tokenStore = useTokenStore()

// 控制新增对话框、封面上传和提交状态
const animeDialogVisible = ref(false)
const coverUploading = ref(false)
const submitting = ref(false)

// 上传或提交期间，阻止重复操作和关闭对话框
const formBusy = computed(() => {
  return coverUploading.value || submitting.value
})

// el-upload 直接发起请求，不经过我们封装的 request
// 因此需要手动携带 Authorization
const uploadHeaders = computed(() => ({
  Authorization: tokenStore.token
}))

// 表单字段与原项目、后端 Anime 对象保持一致
const animeForm = ref({
  title: '',
  coverImage: '',
  description: '',
  releaseDate: '',
  status: 'ongoing'
})
// 只记录当前新增番剧表单上传的封面
const pendingAnimeCoverUrls = new Set()

// 清理一个尚未保存的番剧封面
const cleanupPendingAnimeCover = async (url) => {
  if (!pendingAnimeCoverUrls.has(url)) return true

  try {
    const response = await cleanupPendingUpload(url)

    if (response.data.code !== 200) {
      throw new Error(response.data.message || '封面清理失败')
    }

    pendingAnimeCoverUrls.delete(url)
    return true
  } catch (error) {
    console.warn('清理番剧临时封面失败:', error)
    return false
  }
}

// 清理本次新增番剧表单上传过的封面
const cleanupPendingAnimeCovers = async () => {
  const results = await Promise.all(
    [...pendingAnimeCoverUrls].map(cleanupPendingAnimeCover)
  )

  return results.every(Boolean)
}
// 下拉框显示中文，但向后端提交英文状态值
const statusOptions = [
  { label: '连载中', value: 'ongoing' },
  { label: '已完结', value: 'completed' },
  { label: '暂停', value: 'hiatus' }
]

// 每次打开新增表单时，清空上次填写的资料
const showAddAnimeDialog = () => {
  if (formBusy.value || animeDialogVisible.value) return

  animeForm.value = {
    title: '',
    coverImage: '',
    description: '',
    releaseDate: '',
    status: 'ongoing'
  }

  animeDialogVisible.value = true
}

// 保留原项目的日期限制：不允许选择未来日期
const disabledDate = (date) => {
  return date.getTime() > Date.now()
}

// 上传前检查文件类型
// 返回 false 会取消上传；通过检查后进入上传状态
const beforeCoverUpload = (file) => {
  if (formBusy.value) return false

  if (!file.type.startsWith('image/')) {
    ElMessage.warning('请选择图片文件')
    return false
  }

  coverUploading.value = true
  return true
}

// el-upload 的成功回调直接收到后端 JSON
// 这里使用 result.data，不是 Axios 的 response.data.data
const handleCoverSuccess = (result) => {
  coverUploading.value = false

  // 同时检查业务状态和图片地址
  // 避免后端把“上传失败”等文字返回在 data 中，却被当成图片地址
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

  // 保存图片地址，模板会立即显示封面预览
  animeForm.value.coverImage = result.data
  ElMessage.success('封面上传成功')
  pendingAnimeCoverUrls.add(result.data)
}

// 网络异常或 HTTP 请求失败时，结束上传状态
const handleCoverError = () => {
  coverUploading.value = false
  ElMessage.error('封面上传失败，请稍后重试')
}

// 关闭新增对话框前清理未保存的封面
const handleDialogClose = async (done) => {
  if (formBusy.value) return

  const cleaned = await cleanupPendingAnimeCovers()

  if (!cleaned) {
    ElMessage.warning('番剧封面清理失败，可能仍残留在云端')
  }

  done()
}
// 验证并提交新增番剧资料
const submitAnimeForm = async () => {
  if (formBusy.value) return

  // 与原项目一致，标题和封面为必填项
  const title = animeForm.value.title.trim()

  if (!title) {
    ElMessage.warning('请输入番剧标题')
    return
  }

  if (!animeForm.value.coverImage) {
    ElMessage.warning('请上传番剧封面')
    return
  }

  submitting.value = true

  try {
    // 日期为空时提交 null，符合后端 LocalDate 字段的接收方式
    const response = await addAnime({
      title,
      coverImage: animeForm.value.coverImage,
      description: animeForm.value.description.trim(),
      releaseDate: animeForm.value.releaseDate || null,
      status: animeForm.value.status
    })

    const result = response.data

    // HTTP 请求成功，不代表业务一定成功
    // 例如后端检查到账号没有管理员权限，也会返回错误信息
    if (result.code !== 200) {
      throw new Error(result.message || '新增番剧失败')
    }
const cleaned = await cleanupPendingAnimeCovers()

if (!cleaned) {
  ElMessage.warning('番剧封面清理失败，可能仍残留在云端')
}
    animeDialogVisible.value = false
    ElMessage.success('新增番剧成功')

    // 后端按 id 倒序查询，新建的番剧位于第一页
    if (pageParams.value.pageNum === 1) {
      // 已经在第一页，页码不会变化，需要主动重新查询
      await loadAnimeList()
    } else {
      // 切换回第一页，由已有的 watch 自动查询
      pageParams.value.pageNum = 1
    }
  } catch (error) {
    ElMessage.error(
      error.response?.data?.message ||
      error.message ||
      '新增番剧失败，请稍后重试'
    )
  } finally {
    submitting.value = false
  }
}


// 通知父组件，用户选择了哪部番剧
const emit = defineEmits(['select-anime'])

const handleAnimeClick = (anime) => {
  // 兼容返回 animeId 或 id 的列表数据
  // 数组下标只能用于渲染，不能充当数据库编号
  const animeId = anime.animeId ?? anime.id

  if (animeId == null || animeId === '') {
    ElMessage.error('番剧列表缺少编号，请检查后端 id 字段映射')
    return
  }

  emit('select-anime', animeId)
}

// 记录正在删除的番剧编号，避免重复提交
const deletingAnimeId = ref(null)

// 删除整部番剧前确认，成功后刷新当前页
const handleDeleteAnime = async (anime) => {
  const animeId = anime.animeId ?? anime.id

  if (deletingAnimeId.value !== null) return

  if (animeId == null || animeId === '') {
    ElMessage.error('番剧列表缺少编号，无法删除')
    return
  }

  deletingAnimeId.value = animeId

  try {
    // 删除会移除番剧记录；数据库若设置级联，也会删除关联剧集记录
    await ElMessageBox.confirm(
     `确定删除整部番剧「${anime.title || '未命名番剧'}」吗？本项目的七牛云文件会一并清理；外部链接或仍被其他内容使用的文件会保留。`,
      '删除番剧',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )

    const response = await deleteAnime(animeId)
    const result = response.data

    // HTTP 请求成功不代表业务删除成功，还要检查业务状态码
    if (result.code !== 200) {
      throw new Error(result.message || '删除番剧失败')
    }

    if (result.data) {
  ElMessage.warning(result.data)
} else {
  ElMessage.success('番剧和未被其他内容引用的云文件已删除')
}

    // 删除当前页最后一条时，回到仍然有数据的最后一页
    const remainingTotal = Math.max(0, total.value - 1)
    const lastPage = Math.max(
      1,
      Math.ceil(remainingTotal / pageParams.value.pageSize)
    )

    if (pageParams.value.pageNum > lastPage) {
      pageParams.value.pageNum = lastPage
      // 页码变化后，已有的 watch 会自动重新加载
    } else {
      await loadAnimeList()
    }
  } catch (error) {
    // 用户主动取消确认不算错误
    if (error === 'cancel' || error === 'close') return

    ElMessage.error(
      error.response?.data?.message ||
      error.message ||
      '删除番剧失败'
    )
  } finally {
    deletingAnimeId.value = null
  }
}
</script>

<style scoped>
.anime-manage {
  padding: 20px;
}

/* 根据内容区宽度自动排列，每张卡片至少280px */
.anime-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 24px;
  margin-bottom: 24px;
}

.anime-card {
  min-width: 0;
  overflow: hidden;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 2px 12px rgb(0 0 0 / 4%);
  cursor: pointer;
  transition:
    transform 0.2s,
    box-shadow 0.2s;
}

.anime-card:hover {
  transform: translateY(-4px);
  box-shadow: 0 4px 12px rgb(0 0 0 / 10%);
}

/* 与原项目管理列表一致，封面为16:9 */
.cover-wrapper {
  width: 100%;
  aspect-ratio: 16 / 9;
  overflow: hidden;
}

.cover-image {
  display: block;
  width: 100%;
  height: 100%;
  transition: transform 0.3s;
}

.anime-card:hover .cover-image {
  transform: scale(1.05);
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

.anime-info {
  padding: 16px;
}

.title {
  margin: 0 0 8px;
  overflow: hidden;
  color: #18191c;
  font-size: 16px;
  font-weight: 500;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 状态与首播日期横向排列，空间不足时允许换行 */
.meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}

.release-date {
  color: #909399;
  font-size: 13px;
}

/* 简介最多显示两行 */
.description {
  display: -webkit-box;
  margin: 0;
  overflow: hidden;
  color: #61666d;
  font-size: 13px;
  line-height: 1.5;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.pagination-container {
  display: flex;
  justify-content: center;
  margin-top: 32px;
}

.empty-state {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 300px;
}

:deep(.el-button--primary) {
  border-color: #fb7299;
  background: #fb7299;
}


/* 原项目顶部操作栏与列表之间的间距 */
.action-bar {
  margin-bottom: 24px;
}

/* 原项目新增表单的封面上传区域为200×280 */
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

/* 上传区域显示竖版预览，列表依然保持已有的16:9布局 */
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
/* 将删除操作放在卡片内容底部并靠右对齐 */
.anime-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>