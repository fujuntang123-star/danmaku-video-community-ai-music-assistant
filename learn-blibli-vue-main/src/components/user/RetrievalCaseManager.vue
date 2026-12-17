<template>
  <el-button @click="openCases">检索评测题库</el-button>
  <el-dialog v-model="visible" title="检索评测题库" width="min(850px, 95vw)">
    <el-select v-model="kind" aria-label="检索类型" :disabled="busy" @change="loadCases">
      <el-option label="向量检索" value="rag" />
      <el-option label="混合检索" value="hybrid" />
    </el-select>
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    <el-table :data="items" row-key="id" empty-text="暂无用例">
      <el-table-column prop="id" label="编号" min-width="145" />
      <el-table-column v-if="kind === 'hybrid'" prop="keyword_query" label="关键词" min-width="130" />
      <el-table-column label="查询" min-width="190">
        <template #default="{ row }">{{ row.query ?? row.semantic_query }}</template>
      </el-table-column>
      <el-table-column label="预期歌曲 ID" min-width="115">
        <template #default="{ row }">
          {{ (row.expected_audio_ids ?? [row.expected_audio_id]).join(', ') || '无结果' }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <el-button link type="primary" :disabled="busy" @click="editCase(row)">编辑</el-button>
          <el-button link type="danger" :disabled="busy || items.length <= 1"
                     @click="deleteCase(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-form label-position="top" :disabled="busy || !loaded" @submit.prevent="saveCase">
      <el-form-item v-if="kind === 'hybrid'" label="关键词查询">
        <el-input v-model="keyword" maxlength="2000" />
      </el-form-item>
      <el-form-item label="语义查询">
        <el-input v-model="query" maxlength="2000" />
      </el-form-item>
      <el-form-item :label="kind === 'rag' ? '预期歌曲 ID' : '预期歌曲 ID（按排名顺序）'">
        <el-input v-model="expected"
                  :placeholder="kind === 'rag' ? '填写一个 ID' : '最多三个 ID，用逗号分隔，留空表示无结果'" />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy">
        {{ editingId ? '保存修改' : '新增用例' }}
      </el-button>
      <el-button v-if="editingId" @click="resetForm">取消编辑</el-button>
    </el-form>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '../../utils/request.js'

const visible = ref(false)
const kind = ref('rag')
const items = ref([])
const busy = ref(false)
const loaded = ref(false)
const error = ref('')
const editingId = ref('')
const keyword = ref('')
const query = ref('')
const expected = ref('')
const url = computed(() => '/assistant/admin/retrieval-cases/' + kind.value)

function resetForm() {
  editingId.value = ''
  keyword.value = ''
  query.value = ''
  expected.value = ''
}

async function runAction(work) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await work()
  } catch (cause) {
    error.value = cause.response?.data?.message || cause.message || '题库操作失败'
  } finally {
    busy.value = false
  }
}

async function readCases() {
  const { data } = await request.get(url.value, { timeout: 12000 })
  if (data?.code !== 200 || !Array.isArray(data.data?.items)) {
    throw new Error(data?.message || '无法读取检索题库')
  }
  items.value = data.data.items
  loaded.value = true
}

function loadCases() {
  return runAction(async () => {
    items.value = []
    loaded.value = false
    resetForm()
    await readCases()
  })
}

function openCases() {
  visible.value = true
  if (!busy.value) void loadCases()
}

function editCase(row) {
  editingId.value = row.id
  keyword.value = row.keyword_query ?? ''
  query.value = row.query ?? row.semantic_query
  expected.value = (row.expected_audio_ids ?? [row.expected_audio_id]).join(', ')
}

function saveCase() {
  return runAction(async () => {
    const text = query.value.trim()
    const key = keyword.value.trim()
    const parts = expected.value.trim() ? expected.value.split(/[,，]/).map(s => s.trim()) : []
    const ids = parts.map(Number)
    if (!text || (kind.value === 'hybrid' && !key)) throw new Error('请填写查询内容')
    if (parts.some((part, i) => !/^[1-9]\d*$/.test(part) || ids[i] > 2147483647)
        || new Set(ids).size !== ids.length
        || (kind.value === 'rag' ? ids.length !== 1 : ids.length > 3)) {
      throw new Error('请按要求填写不重复的正整数歌曲 ID')
    }
    const payload = kind.value === 'rag'
      ? { query: text, expected_audio_ids: ids }
      : { keyword_query: key, semantic_query: text, expected_audio_ids: ids }
    const options = { timeout: 12000 }
    const { data } = editingId.value
      ? await request.put(url.value, payload, { ...options, params: { caseId: editingId.value } })
      : await request.post(url.value, payload, options)
    if (data?.code !== 200) throw new Error(data?.message || '保存用例失败')
    resetForm()
    ElMessage.success('用例已保存')
    await readCases()
  })
}

function deleteCase(row) {
  return runAction(async () => {
    const confirmed = await ElMessageBox.confirm('删除用例 ' + row.id + '？', '删除用例', {
      type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消'
    }).then(() => true, () => false)
    if (!confirmed) return
    const { data } = await request.delete(url.value, {
      params: { caseId: row.id }, timeout: 12000
    })
    if (data?.code !== 200) throw new Error(data?.message || '删除用例失败')
    if (editingId.value === row.id) resetForm()
    ElMessage.success('用例已删除')
    await readCases()
  })
}
</script>