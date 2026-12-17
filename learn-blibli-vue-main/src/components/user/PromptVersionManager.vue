<template>
  <section v-loading="loading" class="prompt-versions" aria-labelledby="prompt-versions-title">
       <div class="prompt-versions-header">
      <h2 id="prompt-versions-title">提示词管理</h2>
      <el-button :disabled="busy || feedbackLoading" @click="refreshPromptManager">
        刷新
      </el-button>
    </div>

    <el-form label-position="top" @submit.prevent="saveDraft">
          <el-form-item :label="editingVersion === null ? '新草稿正文' : '编辑草稿 v' + editingVersion">
        <el-input
          ref="draftInput"
          v-model="draftText"
          type="textarea"
          :rows="6"
          :maxlength="12000"
          :disabled="busy"
          show-word-limit
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :disabled="busy" :loading="savingDraft">
                 {{ editingVersion === null ? '保存草稿' : '保存修改' }}
        </el-button>
        <el-button v-if="editingVersion !== null" :disabled="busy" @click="resetDraftForm">
          取消编辑
        </el-button>
      </el-form-item>
    </el-form>

    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-empty
      v-else-if="!loading && !versions.length"
      description="暂无提示词版本"
    />

    <el-collapse v-if="versions.length">
      <el-collapse-item
        v-for="item in versions"
        :key="item.version"
        :name="item.version"
        :title="`v${item.version} · ${statusLabels[item.status] ?? item.status}`"
      >
        <pre class="prompt-text">{{ item.templateText }}</pre>

                <div class="prompt-version-actions">
          <el-button :disabled="busy" @click="useAsDraft(item)">
            用这版建草稿
          </el-button>
          <el-button v-if="item.status === 'draft'"
                     :disabled="busy || isRolloutCandidate(item.version)" @click="editDraft(item)">
            编辑草稿
          </el-button>
          <el-button
            v-if="item.status === 'draft' || (item.status === 'inactive' &&
                  (publishedVersion === null || item.version > publishedVersion))"
            type="primary" :disabled="busy || rollout?.enabled"
            @click="changePublishedVersion(item.version, 'publish')">
            {{ item.status === 'inactive' ? '重新发布' : '发布' }}
          </el-button>
          <el-button v-if="item.status === 'inactive' && publishedVersion !== null && item.version < publishedVersion"
                     type="warning" plain :disabled="busy || rollout?.enabled"
                     @click="changePublishedVersion(item.version, 'rollback')">
            回滚到这版
          </el-button>
          <el-button v-if="item.status === 'published'" type="warning" plain
                     :disabled="busy || rollout?.enabled"
                     @click="changePublishedVersion(item.version, 'disable')">
            停用
          </el-button>
          <el-button v-if="item.status === 'draft' || item.status === 'inactive'" type="danger" plain
                     :disabled="busy || isRolloutCandidate(item.version)"
                     @click="changePublishedVersion(item.version, 'delete')">
            删除
          </el-button>
        </div>
      </el-collapse-item>
    </el-collapse>
        <section class="feedback-metrics" aria-labelledby="prompt-rollout-title">
      <h3 id="prompt-rollout-title">灰度发布</h3>
      <el-alert v-if="rolloutError" :title="rolloutError" type="error" :closable="false" />
      <el-form v-if="rollout" inline :disabled="busy" @submit.prevent="saveRollout">
        <p v-if="rollout.enabled">
          正式版 v{{ publishedVersion }} · 候选 v{{ rollout.candidateVersion }} · 当前 {{ rollout.trafficPercent }}%
        </p>
        <el-form-item v-else label="候选版本">
          <el-select v-model="candidateVersion" placeholder="选择候选" style="width: 155px">
            <el-option v-for="item in rolloutCandidates" :key="item.version"
                       :label="'v' + item.version" :value="item.version" />
          </el-select>
        </el-form-item>
        <el-form-item label="流量比例（%）">
          <el-input-number v-model="trafficPercent" :min="1" :max="99" :precision="0" />
        </el-form-item>
        <el-button type="primary" native-type="submit"
                   :disabled="busy || !trafficPercent || (!rollout.enabled && (!candidateVersion || !publishedVersion))">
          {{ rollout.enabled ? '更新比例' : '开启灰度' }}
        </el-button>
        <template v-if="rollout.enabled">
          <el-button :disabled="busy" @click="changeRollout('stop')">停止灰度</el-button>
          <el-button type="warning" :disabled="busy" @click="changeRollout('promote')">全量发布</el-button>
        </template>
      </el-form>
    </section>
        <section class="feedback-metrics" aria-labelledby="prompt-online-metrics-title">
      <div class="prompt-versions-header">
        <h3 id="prompt-online-metrics-title">线上运行指标</h3>
        <el-select v-model="metricsDays" class="feedback-days" aria-label="线上指标时段"
                   :disabled="metricsLoading" @change="loadPromptMetrics">
          <el-option label="最近 7 天" :value="7" />
          <el-option label="最近 30 天" :value="30" />
          <el-option label="最近 90 天" :value="90" />
        </el-select>
      </div>
      <p v-if="metricsLoading" role="status">正在读取线上指标…</p>
      <el-alert v-else-if="metricsError" :title="metricsError" type="error" :closable="false" />
      <el-table v-else-if="onlineMetrics" :data="onlineMetrics.items" empty-text="该时段暂无记录">
        <el-table-column label="提示词版本" min-width="145">
          <template #default="{ row }">
            {{ row.promptVersion === 'none' ? '版本未记录' : row.promptVersion }}
          </template>
        </el-table-column>
        <el-table-column prop="model" label="模型" min-width="125" />
        <el-table-column label="请求 / 模型调用" min-width="145">
          <template #default="{ row }">
            {{ row.requestCount }} / {{ row.modelCalls }}
            <span v-if="row.requestCount < onlineMetrics.minimumSampleSize">（样本不足）</span>
          </template>
        </el-table-column>
        <el-table-column label="出错请求" min-width="125">
          <template #default="{ row }">
            {{ row.errorCount }}（{{ (row.errorRate * 100).toFixed(1) }}%）
          </template>
        </el-table-column>
        <el-table-column label="平均 / P95 耗时（ms）" min-width="170">
          <template #default="{ row }">{{ row.averageLatencyMs }} / {{ row.p95LatencyMs }}</template>
        </el-table-column>
        <el-table-column label="输入 / 输出 Token" min-width="150">
          <template #default="{ row }">{{ row.inputTokens }} / {{ row.outputTokens }}</template>
        </el-table-column>
        <el-table-column label="估算费用" min-width="115">
          <template #default="{ row }">{{ row.estimatedCost ?? '未配置单价' }}</template>
        </el-table-column>
      </el-table>
    </section>
        <section class="feedback-metrics" aria-labelledby="feedback-metrics-title">
      <div class="prompt-versions-header">
        <h3 id="feedback-metrics-title">回答反馈统计</h3>
        <el-select
          v-model="feedbackDays"
          class="feedback-days"
          aria-label="反馈统计时段"
          :disabled="feedbackLoading"
          @change="loadFeedbackMetrics"
        >
          <el-option label="最近 7 天" :value="7" />
          <el-option label="最近 30 天" :value="30" />
          <el-option label="最近 90 天" :value="90" />
        </el-select>
      </div>

      <p v-if="feedbackLoading" role="status">正在读取反馈统计…</p>
      <el-alert
        v-else-if="feedbackError"
        :title="feedbackError"
        type="error"
        :closable="false"
      />
      <el-table
        v-else-if="feedbackSummary"
        :data="feedbackSummary.versions"
        empty-text="该时段暂无评价"
      >
        <el-table-column prop="promptVersion" label="提示词版本" min-width="150" />
        <el-table-column prop="feedbackCount" label="评价总数" min-width="90" />
        <el-table-column prop="helpfulCount" label="有帮助" min-width="80" />
        <el-table-column prop="notHelpfulCount" label="没帮助" min-width="80" />
        <el-table-column label="没帮助的原因" min-width="220">
  <template #default="{ row }">
    {{ formatFeedbackReasons(row) }}
  </template>
</el-table-column>
        <el-table-column label="有帮助比例" min-width="160">
          <template #default="{ row }">
            {{ (row.helpfulRate * 100).toFixed(1) }}%
            <span v-if="row.feedbackCount < feedbackSummary.minimumSampleSize">
              （样本不足）
            </span>
          </template>
        </el-table-column>
      </el-table>
    </section>
  </section>
</template>

<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '../../utils/request.js'

const statusLabels = {
  published: '已发布',
  draft: '草稿',
  inactive: '已停用'
}

const versions = ref([])
const loading = ref(false)
const error = ref('')

const draftInput = ref(null)
const editingVersion = ref(null)
const draftText = ref('')
const savingDraft = ref(false)
const changingVersion = ref(null)

// 找出当前生效的版本，页面只展示更早的已停用版本的回滚按钮。
const publishedVersion = computed(() =>
  versions.value.find(item => item.status === 'published')?.version ?? null
)

const busy = computed(() =>
  loading.value || savingDraft.value || changingVersion.value !== null || rolloutBusy.value
)

async function loadVersions() {
  loading.value = true
  error.value = ''

  try {
    // 复用现有请求实例附加登录令牌。后端的 Result.data 是版本数组。
    const { data: result } = await request.get('/assistant/admin/prompts')
    if (result?.code !== 200 || !Array.isArray(result.data)) {
      error.value = result?.message || '提示词列表读取失败'
      return
    }

    versions.value = result.data
  } catch (cause) {
    error.value = cause.response?.data?.message || '提示词列表读取失败'
  } finally {
    loading.value = false
  }
}

function useAsDraft(item) {
  editingVersion.value = null
  draftText.value = item.templateText
}

function resetDraftForm() {
  editingVersion.value = null
  draftText.value = ''
}

function isRolloutCandidate(version) {
  return rollout.value?.enabled && rollout.value.candidateVersion === version
}

async function editDraft(item) {
  if (busy.value || isRolloutCandidate(item.version)) return
  editingVersion.value = item.version
  draftText.value = item.templateText
  await nextTick()
  draftInput.value?.focus()
}

async function saveDraft() {
  if (busy.value) return
  const version = editingVersion.value
  const templateText = draftText.value.trim()
  if (templateText.length < 20 || templateText.length > 12000) {
    ElMessage.warning('提示词长度须在 20 到 12000 字符之间')
    return
  }

  savingDraft.value = true
  try {
    const base = '/assistant/admin/prompts'
    const { data: result } = version === null
      ? await request.post(base + '/drafts', { templateText })
      : await request.put(base + '/' + version, { templateText })
    if (result?.code !== 200) throw new Error(result?.message || '保存草稿失败')
    resetDraftForm()
    ElMessage.success(version === null ? '草稿已保存' : '草稿已更新')
    await loadVersions()
  } catch (cause) {
    ElMessage.error(cause.response?.data?.message || cause.message || '保存草稿失败')
  } finally {
    savingDraft.value = false
  }
}

async function changePublishedVersion(version, action) {
  if (busy.value) return
  const labels = { publish: '发布', rollback: '回滚', disable: '停用', delete: '删除' }
  const messages = {
    publish: '发布后，新聊天会使用这版提示词。',
    rollback: '回滚后，新聊天会使用这版提示词。',
    disable: '停用后，新聊天会使用内置提示词，直到重新发布一个版本。',
    delete: '删除后，版本正文将无法恢复。'
  }
  const label = labels[action]
  changingVersion.value = version

  try {
    const confirmed = await ElMessageBox.confirm(
      messages[action], label + ' v' + version,
      { type: 'warning', confirmButtonText: label, cancelButtonText: '取消' }
    ).then(() => true, () => false)
    if (!confirmed) return

    const url = '/assistant/admin/prompts/' + version
    const { data: result } = action === 'delete'
      ? await request.delete(url)
      : await request.post(url + '/' + action)
    if (result?.code !== 200) throw new Error(result?.message || label + '失败')
    if (editingVersion.value === version) resetDraftForm()
    ElMessage.success('v' + version + ' 已' + label)
    await loadVersions()
  } catch (cause) {
    ElMessage.error(cause.response?.data?.message || cause.message || label + '失败')
  } finally {
    changingVersion.value = null
  }
}

const feedbackReasonColumns = [
  { key: 'inaccurateCount', label: '内容不准确' },
  { key: 'misunderstoodCount', label: '没有理解问题' },
  { key: 'badRecommendationCount', label: '推荐不合适' },
  { key: 'tooLongCount', label: '内容太长' },
  { key: 'otherReasonCount', label: '其他原因' }
]

// 只展示当前版本在所选时段内收到过的原因。
function formatFeedbackReasons(row) {
  return feedbackReasonColumns
    .filter(({ key }) => row[key] > 0)
    .map(({ key, label }) => `${label}（${row[key]}）`)
    .join('、') || '—'
}
const feedbackDays = ref(7)
const feedbackLoading = ref(false)
const feedbackError = ref('')
const feedbackSummary = ref(null)

async function loadFeedbackMetrics() {
  if (feedbackLoading.value) return

  feedbackLoading.value = true
  feedbackError.value = ''

  try {
    // 复用现有请求实例携带登录令牌，把选中的天数传给 8080。
    const { data: result } = await request.get('/assistant/admin/prompts/feedback-metrics', {
      params: { days: feedbackDays.value }
    })

    if (result?.code !== 200 || !Array.isArray(result.data?.versions)) {
      throw new Error(result?.message || '反馈统计读取失败')
    }

    feedbackSummary.value = result.data
  } catch (cause) {
    feedbackSummary.value = null
    feedbackError.value = cause.response?.data?.message || cause.message || '反馈统计读取失败'
  } finally {
    feedbackLoading.value = false
  }
}

async function refreshPromptManager() {
  if (busy.value || feedbackLoading.value) return

     await Promise.all([loadVersions(), loadFeedbackMetrics(), loadRollout(), loadPromptMetrics()])
}

const rolloutUrl = '/assistant/admin/prompts/rollout'
const rollout = ref(null)
const rolloutError = ref('')
const rolloutBusy = ref(false)
const candidateVersion = ref(null)
const trafficPercent = ref(10)
const rolloutCandidates = computed(() =>
  versions.value.filter(item => ['draft', 'inactive'].includes(item.status))
)

async function loadRollout() {
  rolloutError.value = ''
  try {
    const { data } = await request.get(rolloutUrl)
    if (data?.code !== 200 || typeof data.data?.enabled !== 'boolean') {
      throw new Error(data?.message || '灰度状态读取失败')
    }
    rollout.value = data.data
    if (data.data.enabled) {
      candidateVersion.value = data.data.candidateVersion
      trafficPercent.value = data.data.trafficPercent
    }
  } catch (cause) {
    rollout.value = null
    rolloutError.value = cause.response?.data?.message || cause.message
  }
}

function saveRollout() {
  return changeRollout(rollout.value?.enabled ? 'update' : 'start')
}

async function changeRollout(action) {
  if (busy.value || !rollout.value) return
  rolloutBusy.value = true
  rolloutError.value = ''
  try {
    if (action === 'promote') {
      const confirmed = await ElMessageBox.confirm(
        '将候选版本设为正式版，后续新请求都会使用该版本。',
        '确认全量发布',
        { type: 'warning', confirmButtonText: '全量发布', cancelButtonText: '取消' }
      ).then(() => true, () => false)
      if (!confirmed) return
    }

    const payload = { candidateVersion: candidateVersion.value, trafficPercent: trafficPercent.value }
    const responses = {
      start: () => request.post(rolloutUrl, payload),
      update: () => request.put(rolloutUrl, payload),
      stop: () => request.delete(rolloutUrl),
      promote: () => request.post(rolloutUrl + '/promote')
    }
    const { data } = await responses[action]()
    if (data?.code !== 200 || typeof data.data?.enabled !== 'boolean') {
      throw new Error(data?.message || '灰度操作失败')
    }
    rollout.value = data.data
    if (action === 'promote') candidateVersion.value = null
    ElMessage.success('灰度设置已更新')
    await Promise.all([loadVersions(), loadRollout()])
  } catch (cause) {
    rolloutError.value = cause.response?.data?.message || cause.message
  } finally {
    rolloutBusy.value = false
  }
}

const metricsDays = ref(7)
const onlineMetrics = ref(null)
const metricsLoading = ref(false)
const metricsError = ref('')

async function loadPromptMetrics() {
  if (metricsLoading.value) return
  metricsLoading.value = true
  metricsError.value = ''
  try {
    const { data } = await request.get('/assistant/admin/prompts/metrics', {
      params: { days: metricsDays.value }, timeout: 12000
    })
    if (data?.code !== 200 || !Array.isArray(data.data?.items)) {
      throw new Error(data?.message || '线上指标读取失败')
    }
    onlineMetrics.value = data.data
  } catch (cause) {
    onlineMetrics.value = null
    metricsError.value = cause.response?.data?.message || cause.message
  } finally {
    metricsLoading.value = false
  }
}

onMounted(refreshPromptManager)
</script>

<style scoped>
.prompt-versions {
  min-height: 160px;
}

.prompt-versions-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.prompt-versions-header h2 {
  margin: 0;
  font-size: 18px;
}

.prompt-version-actions {
  margin-top: 12px;
}

.feedback-metrics {
  margin-top: 24px;
}

.feedback-days {
  width: 140px;
}
.prompt-text {
  margin: 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  font: inherit;
}
</style>    