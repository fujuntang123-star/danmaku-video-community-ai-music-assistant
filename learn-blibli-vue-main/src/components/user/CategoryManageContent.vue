<template>
  <section class="category-content">
    <header class="category-header">
      <h2>专栏分类</h2>

      <el-button type="primary" @click="openAddDialog">
        <el-icon><Plus /></el-icon>
        新增分类
      </el-button>
    </header>

    <!-- 查询期间显示加载状态 -->
    <el-skeleton v-if="loading" :rows="4" animated />

    <!-- 加载失败时允许重试 -->
    <el-empty
      v-else-if="errorMessage"
      :description="errorMessage"
    >
      <el-button type="primary" @click="loadCategories">
        重新加载
      </el-button>
    </el-empty>

    <!-- 分类列表 -->
    <el-table
      v-else-if="categories.length > 0"
      :data="categories"
      row-key="id"
      style="width: 100%"
    >
      <el-table-column prop="categoryName" label="分类名称" />
      <el-table-column prop="categoryAlias" label="分类别名" />
      <el-table-column prop="createTime" label="创建时间" min-width="180" />
    </el-table>

    <!-- 查询成功但列表为空 -->
    <el-empty v-else description="暂无分类" />

    <!-- 新增分类表单 -->
    <el-dialog
      v-model="dialogVisible"
      title="新增分类"
      width="480px"
      :close-on-click-modal="false"
      :show-close="!submitting"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="86px"
        :disabled="submitting"
      >
        <el-form-item label="分类名称" prop="categoryName">
          <el-input
            v-model="form.categoryName"
            maxlength="32"
            show-word-limit
            placeholder="请输入分类名称"
          />
        </el-form-item>

        <el-form-item label="分类别名" prop="categoryAlias">
          <el-input
            v-model="form.categoryAlias"
            maxlength="32"
            show-word-limit
            placeholder="请输入分类别名"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button :disabled="submitting" @click="dialogVisible = false">
          取消
        </el-button>

        <el-button
          type="primary"
          :loading="submitting"
          @click="submitCategory"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Plus } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { addCategory, getCategories } from '../../api/category.js'

// 分类列表及查询状态
const categories = ref([])
const loading = ref(false)
const errorMessage = ref('')

// 新增对话框和表单状态
const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref(null)

// 新增分类表单
const form = reactive({
  categoryName: '',
  categoryAlias: ''
})

// 与数据库字段长度一致
const rules = {
  categoryName: [
    { required: true, message: '请输入分类名称', trigger: 'blur' },
    { max: 32, message: '分类名称不能超过32个字符', trigger: 'blur' }
  ],
  categoryAlias: [
    { required: true, message: '请输入分类别名', trigger: 'blur' },
    { max: 32, message: '分类别名不能超过32个字符', trigger: 'blur' }
  ]
}

// 加载当前用户的分类
const loadCategories = async () => {
  loading.value = true
  errorMessage.value = ''

  try {
    const response = await getCategories()
    const result = response.data

    if (result.code !== 200) {
      throw new Error(result.message || '获取分类失败')
    }

    categories.value = Array.isArray(result.data) ? result.data : []
  } catch (error) {
    errorMessage.value =
      error.response?.data?.message ||
      error.message ||
      '获取分类失败'
  } finally {
    loading.value = false
  }
}

// 打开表单时清空上次输入
const openAddDialog = () => {
  form.categoryName = ''
  form.categoryAlias = ''
  dialogVisible.value = true
}

// 校验后新增分类，再重新查询列表
const submitCategory = async () => {
  if (submitting.value) return

  const valid = await formRef.value
    .validate()
    .catch(() => false)

  if (!valid) return

  const categoryName = form.categoryName.trim()
  const categoryAlias = form.categoryAlias.trim()

  if (!categoryName || !categoryAlias) {
    ElMessage.warning('分类名称和别名不能为空')
    return
  }

  submitting.value = true

  try {
    const response = await addCategory({
      categoryName,
      categoryAlias
    })
    const result = response.data

    if (result.code !== 200) {
      throw new Error(result.message || '新增分类失败')
    }

    dialogVisible.value = false
    ElMessage.success('分类新增成功')
    await loadCategories()
  } catch (error) {
    ElMessage.error(
      error.response?.data?.message ||
      error.message ||
      '新增分类失败'
    )
  } finally {
    submitting.value = false
  }
}

// 首次进入“专栏”栏目时加载分类
onMounted(loadCategories)
</script>

<style scoped>
.category-content {
  width: 100%;
}

.category-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}

.category-header h2 {
  margin: 0;
  color: #303133;
  font-size: 20px;
  font-weight: 600;
}
</style>