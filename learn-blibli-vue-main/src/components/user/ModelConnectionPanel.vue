<template>
  <section aria-labelledby="model-test-title">
    <div class="model-test-header">
      <h2 id="model-test-title">模型连接</h2>
      <div class="model-test-actions">
    <el-button @click="openModelInvocations">最近模型调用</el-button>
    <el-button @click="openRagCacheMetrics">缓存监控</el-button>
  <el-button
    :disabled="busy || !models.length"
    :loading="defaultUpdate === ''"
    @click="updateDefaultModel('')"
  >
    恢复 Agent 默认
  </el-button>
  <el-button :disabled="busy" :loading="loading" @click="loadModels()">
    刷新
  </el-button>
</div>
    </div>

    <p>每次测试会向该模型发送一条短请求，并消耗少量 Token。</p>
    <el-alert v-if="loadError" :title="loadError" type="error" :closable="false" />

    <el-table v-loading="loading" :data="models" row-key="id" empty-text="暂无可测试的模型">
  <el-table-column prop="provider" label="服务商" min-width="95" />
  <el-table-column prop="model" label="模型" min-width="145" />

  <el-table-column label="显示名称" min-width="170">
    <template #default="{ row }">
      <el-input
        v-model="row.draftDisplayName"
        size="small"
        :maxlength="80"
        :aria-label="`显示名称 · ${row.model}`"
        :disabled="busy"
      />
    </template>
  </el-table-column>

  <el-table-column label="用户可选" width="105">
    <template #default="{ row }">
      <el-switch
        v-model="row.draftUserSelectable"
        :aria-label="`用户可选 · ${row.model}`"
        :disabled="busy"
      />
    </template>
  </el-table-column>
<el-table-column label="默认模型" width="135">
  <template #default="{ row }">
    <el-tag v-if="row.default" size="small">系统默认</el-tag>
    <el-button
      v-else
      size="small"
      :disabled="busy"
      :loading="defaultUpdate === row.id"
      @click="updateDefaultModel(row.id)"
    >
      设为默认
    </el-button>
  </template>
</el-table-column>
<el-table-column label="估算单价（每百万 Token）" min-width="200">
  <template #default="{ row }">
    <template v-if="row.inputPricePerMillion != null && row.outputPricePerMillion != null">
      <div>输入 {{ row.inputPricePerMillion }}</div>
      <div>输出 {{ row.outputPricePerMillion }}</div>
    </template>
    <span v-else>—</span>
  </template>
</el-table-column>
  <el-table-column label="结果" min-width="185">
    <template #default="{ row }">
      <span role="status">{{ resultText(row) }}</span>
<div v-if="row.connectionCheck">
  <small>{{ formatCheckTime(row.connectionCheck.checkedAt) }}</small>
</div>
    </template>
  </el-table-column>

  <el-table-column label="操作" width="185">
    <template #default="{ row }">
      <el-button
        size="small"
        :loading="testingModelId === row.id"
        :disabled="busy"
        @click="testModel(row)"
      >
        测试连接
      </el-button>
      <el-button
        size="small"
        type="primary"
        :loading="savingModelId === row.id"
        :disabled="busy || !settingsChanged(row)"
        @click="saveModelSettings(row)"
      >
        保存
      </el-button>
    </template>
  </el-table-column>
</el-table>
<el-dialog
  :model-value="invocationsPanel !== null"
  title="最近模型调用"
  width="min(1000px, 94vw)"
  @update:model-value="!$event && (invocationsPanel = null)"
>
  <div style="display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 12px">
    <el-select
      v-model="invocationModelId"
            placeholder="全部模型"
      aria-label="模型调用记录筛选"
      style="width: 240px; max-width: 100%"
      @change="openModelInvocations"
    >
      <el-option label="全部模型" value="" />
      <el-option
        v-for="model in models"
        :key="model.id"
        :label="`${model.displayName} · ${model.provider}`"
        :value="model.id"
      />
    </el-select>
    <el-select
      v-model="invocationStatus"
      aria-label="调用状态筛选"
      style="width: 180px; max-width: 100%"
      @change="openModelInvocations"
    >
      <el-option label="全部状态" value="all" />
      <el-option
        v-for="(label, status) in invocationStatusLabels"
        :key="status"
        :label="label"
        :value="status"
      />
    </el-select>
        <el-select
      v-model="invocationDays"
      aria-label="时间范围筛选"
      style="width: 160px; max-width: 100%"
      @change="openModelInvocations"
    >
      <el-option label="全部时间" :value="0" />
      <el-option label="最近 24 小时" :value="1" />
      <el-option label="最近 7 天" :value="7" />
      <el-option label="最近 30 天" :value="30" />
      <el-option label="最近 90 天" :value="90" />
    </el-select>
        <el-input
      v-model="invocationTraceInput"
      aria-label="追踪 ID"
      placeholder="粘贴完整追踪 ID"
      :maxlength="191"
      style="width: 300px; max-width: 100%"
      clearable
      @keyup.enter="searchModelInvocations"
      @clear="searchModelInvocations"
    >
      <template #append>
        <el-button @click="searchModelInvocations">查询</el-button>
      </template>
    </el-input>
        <el-checkbox v-model="invocationFallbackOnly" @change="openModelInvocations">
      仅看备用模型接手
    </el-checkbox>
  </div>
    <div
    v-if="invocationsPanel?.summary"
    style="display: flex; flex-wrap: wrap; gap: 12px 28px; margin-bottom: 12px"
  >
    <el-statistic title="筛选结果（条）" :value="invocationsPanel.summary.recordCount" />
    <el-statistic title="模型调用（次）" :value="invocationsPanel.summary.callCount" />
        <el-statistic
      v-if="invocationsPanel.summary.fallbackCount != null"
      title="备用模型接手（次）"
      :value="invocationsPanel.summary.fallbackCount"
    />
    <el-statistic
  v-if="invocationsPanel.summary.cancelledCount != null"
  title="用户中断（次）"
  :value="invocationsPanel.summary.cancelledCount"
/>
    <el-statistic title="输入 Token" :value="invocationsPanel.summary.inputTokenCount" />
    <el-statistic title="输出 Token" :value="invocationsPanel.summary.outputTokenCount" />
        <el-statistic
      v-if="invocationsPanel.summary.averageFirstTokenMs != null"
      title="平均首 Token"
      :value="Math.round(invocationsPanel.summary.averageFirstTokenMs)"
      suffix="ms"
    />
     <div>
      <el-statistic
        title="估算费用"
        :formatter="() => invocationsPanel?.summary?.estimatedCost ?? '暂无估算'"
      />
      <small v-if="invocationsPanel.summary.estimatedUsageCount != null">
        含 {{ invocationsPanel.summary.estimatedUsageCount }} 条中断估算
      </small>
    </div>
  </div>
  
  <p v-if="invocationsPanel?.loading" role="status">正在读取模型调用记录…</p>
  <el-alert
    v-else-if="invocationsPanel?.error"
    :title="invocationsPanel.error"
    type="error"
    :closable="false"
  />
  <el-table
    v-else-if="invocationsPanel"
    :data="invocationsPanel.items"
    row-key="traceId"
    empty-text="暂无模型调用记录"
  >
      <el-table-column type="expand" label="步骤" width="56">
      <template #default="{ row }">
                <div style="padding: 8px 16px">
          <div>请求模型 · {{ row.requestedModelId ?? '未记录' }}</div>
          <div>
            实际模型 · {{ row.provider }}:{{ row.model }}
            <el-tag
              v-if="row.requestedModelId && row.requestedModelId !== (row.provider + ':' + row.model)"
              type="warning"
              size="small"
            >
              备用模型接手
            </el-tag>
          </div>
                    <div v-if="row.fallbackReason">
            接手原因 · {{ invocationFallbackReasonLabels[row.fallbackReason] ?? row.fallbackReason }}
          </div>
        </div>
        <ol v-if="row.agentSteps?.length" style="margin: 0; padding: 8px 12px 8px 36px">
          <li v-for="(step, index) in row.agentSteps" :key="index">
            {{ invocationAgentLabels[step.agent] ?? step.agent }}
            · {{ invocationAgentStatusLabels[step.status] ?? step.status ?? '未知' }}
            <span v-if="step.durationMs != null">· {{ step.durationMs }} 毫秒</span>
          </li>
        </ol>
        <p v-else style="margin: 0; padding: 8px 16px">暂无 Agent 步骤记录</p>
                <div style="padding: 8px 16px">
                    <strong>本次调用估算费用</strong>
          <span v-if="row.usageSource === 'unavailable'"> · 未知</span>
          <span v-else-if="row.estimatedCost == null"> · 暂无估算</span>
          <span v-else>
            · {{ row.usageSource === 'estimated' ? '≈ ' : '' }}{{ row.estimatedCost }}
          </span>
        </div>
                <div v-if="row.stopReason" style="padding: 8px 16px">
          <strong>预算限制原因</strong>
          <span> · {{ invocationStopReasonLabels[row.stopReason] ?? row.stopReason }}</span>
        </div>
                <div style="padding: 8px 16px 12px">
          <strong>工具执行</strong>
          <ul v-if="row.toolExecutions?.length" style="margin: 4px 0 0; padding-left: 20px">
            <li v-for="(tool, index) in row.toolExecutions" :key="index">
              第 {{ tool.round }} 轮 · {{ tool.tool }} ·
              {{ tool.success === true ? '成功' : tool.success === false ? '失败' : '未知' }}
              <span v-if="tool.durationMs != null"> · {{ tool.durationMs }} 毫秒</span>
              <span v-if="tool.errorCode">（{{ tool.errorCode }}）</span>
            </li>
          </ul>
          <p v-else style="margin: 4px 0 0">暂无工具执行明细</p>
        </div>
      </template>
    </el-table-column>
    <el-table-column label="时间" min-width="165">
      <template #default="{ row }">{{ row.createdAt?.replace('T', ' ') }}</template>
    </el-table-column>
    <el-table-column prop="model" label="模型" min-width="120" />
    <el-table-column prop="modelCalls" label="调用次数" width="90" />
    <el-table-column label="输入 / 输出 Token" min-width="145">
         <template #default="{ row }">
        <span v-if="row.usageSource === 'unavailable'">用量未知</span>
        <span v-else>
          {{ row.usageSource === 'estimated' ? '≈ ' : '' }}{{ row.inputTokens }} / {{ row.outputTokens }}
          <small v-if="row.usageSource === 'estimated'">（估算）</small>
        </span>
      </template>
    </el-table-column>
        <el-table-column label="首 Token / 总耗时" min-width="150">
      <template #default="{ row }">
        {{ row.firstTokenMs == null ? '—' : row.firstTokenMs + ' ms' }}
        / {{ row.latencyMs }} ms
      </template>
    </el-table-column>
        <el-table-column label="事件 / 字符" min-width="112">
      <template #default="{ row }">
        {{ row.streamEventCount ?? '—' }} / {{ row.streamCharCount ?? '—' }}
      </template>
    </el-table-column>
        <el-table-column label="流式状态" width="108">
      <template #default="{ row }">
        {{ invocationStreamStatusLabels[row.streamStatus] ?? '—' }}
        <small v-if="row.interruptedAtChars > 0" style="display: block">
  中断于 {{ row.interruptedAtChars }} 字符
</small>
      </template>
    </el-table-column>
        <el-table-column label="状态" width="100">
      <template #default="{ row }">
        {{ invocationStatusLabels[row.status] ?? row.status }}
      </template>
    </el-table-column>
       <el-table-column label="追踪 ID" min-width="200">
      <template #default="{ row }">
        <div class="invocation-trace-cell">
          <span class="invocation-trace-text" :title="row.traceId">{{ row.traceId }}</span>
          <el-button link type="primary" @click.stop="copyInvocationTraceId(row.traceId)">
            复制
          </el-button>
        </div>
      </template>
    </el-table-column>
  </el-table>
    <el-pagination
    v-if="invocationsPanel?.summary?.recordCount > 20"
    :current-page="invocationsPanel.page"
    :page-size="20"
    :total="invocationsPanel.summary.recordCount"
    layout="prev, pager, next"
    @update:current-page="loadModelInvocations"
  />
</el-dialog>
<el-dialog
  :model-value="ragCachePanel !== null"
   title="缓存监控"
  width="min(650px, 94vw)"
  @update:model-value="!$event && (ragCachePanel = null)"
>
  <p v-if="ragCachePanel?.loading" role="status">正在读取缓存指标…</p>
  <el-alert
    v-else-if="ragCachePanel?.error"
    :title="ragCachePanel.error"
    type="error"
    :closable="false"
  />
     <template v-else-if="ragCachePanel?.stats">
    <el-alert
      v-if="ragCachePanel.stats.ragAvailable === false"
      title="RAG 缓存指标暂不可用，以下仅显示 Prompt 缓存"
      type="warning"
      :closable="false"
    />
    <div style="display: flex; flex-wrap: wrap; gap: 12px 24px; margin-top: 12px">
      <el-statistic title="总命中" :value="cacheMetrics.totals.hits" />
      <el-statistic title="总未命中" :value="cacheMetrics.totals.misses" />
      <el-statistic title="并发合并" :value="cacheMetrics.totals.coalescedRequests" />
      <el-statistic title="当前条目" :value="cacheMetrics.totals.entries" />
    </div>
    <el-descriptions
      v-for="{ key, title, stats } in cacheMetrics.cards"
      :key="key"
      :title="title"
      :column="2"
      border
      style="margin-top: 16px"
    >
      <el-descriptions-item label="命中">{{ stats.hits }}</el-descriptions-item>
      <el-descriptions-item label="未命中">{{ stats.misses }}</el-descriptions-item>
      <el-descriptions-item label="命中率">{{ (stats.hitRate * 100).toFixed(2) }}%</el-descriptions-item>
      <el-descriptions-item label="并发合并">{{ stats.coalescedRequests ?? 0 }}</el-descriptions-item>
      <el-descriptions-item label="当前条目 / 容量">
        {{ stats.entries }} / {{ stats.maxEntries }}
      </el-descriptions-item>
      <el-descriptions-item label="有效期">{{ stats.ttlSeconds }} 秒</el-descriptions-item>
    </el-descriptions>
  </template>
  <template #footer>
    <el-button :loading="ragCachePanel?.loading" @click="openRagCacheMetrics">刷新指标</el-button>
  </template>
</el-dialog>
  </section>
</template>

<script setup>
import { computed, onMounted, ref, shallowRef } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '../../utils/request.js'
const ragCachePanel = shallowRef(null)

const cacheMetrics = computed(() => {
  const stats = ragCachePanel.value?.stats
  const totals = { hits: 0, misses: 0, coalescedRequests: 0, entries: 0 }
  if (!stats) return { cards: [], totals }

  const cards = [
    { key: 'search', title: '向量检索结果缓存', stats: stats.ragAvailable === false ? null : stats },
    { key: 'embedding', title: 'Embedding 缓存', stats: stats.embedding },
    { key: 'evaluation', title: '评测 Prompt 缓存', stats: stats.evaluationPrompt },
    { key: 'active', title: '生产 Prompt 缓存', stats: stats.activePrompt }
  ].filter(card => card.stats)

  for (const { stats: item } of cards) {
    totals.hits += item.hits
    totals.misses += item.misses
    totals.coalescedRequests += item.coalescedRequests ?? 0
    totals.entries += item.entries
  }

  return { cards, totals }
})

async function openRagCacheMetrics() {
  const pending = { loading: true }
  ragCachePanel.value = pending
  try {
    const { data: result } = await request.get('/assistant/admin/cache/rag', {
      timeout: 12000
    })
    if (ragCachePanel.value !== pending) return

    const stats = result?.data?.items?.[0]
    if (result?.code !== 200 || !stats) {
      throw new Error(result?.message || '无法读取向量检索缓存指标')
    }

    ragCachePanel.value = { stats }
  } catch (error) {
    if (ragCachePanel.value === pending) {
      ragCachePanel.value = {
        error: error.response?.data?.message || error.message || '无法读取向量检索缓存指标'
      }
    }
  }
}

const models = ref([])
const invocationsPanel = shallowRef(null)
const invocationModelId = ref('')
const invocationStatus = ref('all')
const invocationDays = ref(0)
const invocationTraceInput = ref('')
const invocationTraceId = ref('')
const invocationFallbackOnly = ref(false)
const invocationStreamStatusLabels = {
  completed: '已完成',
  error: '流式异常',
  cancelled: '用户中断'
}
const invocationStatusLabels = {
  success: '成功',
  error: '出错',
  budget: '预算限制',
  cancelled: '用户中断',
  stream_error: '流式异常'
}

const invocationAgentLabels = {
  candidate_agent: '生成候选答案',
  fact_check_agent: '校验答案',
  recovery_agent: '保留候选答案',
  answer_agent: '生成最终回答'
}

const invocationAgentStatusLabels = {
  completed: '完成',
  skipped: '跳过',
  failed: '失败'
}
const invocationStopReasonLabels = {
  tool_call_limit: '达到工具调用次数上限',
  model_call_limit: '达到模型调用次数上限',
  token_limit: '达到本次请求的 Token 上限',
  time_limit: '达到本次请求的执行时限'
}
const invocationFallbackReasonLabels = {
  timeout: '原模型响应超时',
  connection_error: '原模型连接异常',
  quota_exhausted: '原模型额度不足',
  rate_limited: '原模型请求受限（HTTP 429）',
  provider_error: '原模型服务异常'
}
const loading = ref(false)
const loadError = ref('')
const testingModelId = ref('')

const savingModelId = ref('')
const defaultUpdate = ref(null)
const busy = computed(() =>
  loading.value ||
  Boolean(testingModelId.value || savingModelId.value) ||
  defaultUpdate.value !== null
)

const settingsChanged = (row) =>
  row.draftDisplayName.trim() !== row.displayName ||
  row.draftUserSelectable !== row.userSelectable

const failureLabels = {
  timeout: '请求超时',
  connection_failed: '无法连接模型服务',
  empty_response: '模型返回了空回答'
}

const formatCheckTime = new Intl.DateTimeFormat('zh-CN', {
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23'
}).format

const resultText = (row) => {
  if (testingModelId.value === row.id) return '测试中…'
  const result = row.connectionCheck
  if (!result) return '未测试'
  if (result.ok) return `连接成功 · ${result.latencyMs} 毫秒`
  const reason = failureLabels[result.code] || result.code || '未知错误'
  return `连接失败 · ${reason}`
}

const loadModels = async (preserveDrafts = false) => {
  if (busy.value) return
  loading.value = true
  loadError.value = ''
  try {
       const { data } = await request.get('/assistant/admin/models')
    if (data.code !== 200 || !Array.isArray(data.data)) {
      throw new Error(data.message || '读取模型列表失败')
    }
        models.value = data.data.map(model => {
  const previous = preserveDrafts ? models.value.find(row => row.id === model.id) : null

  return {
    ...model,
    draftDisplayName: previous && previous.draftDisplayName !== previous.displayName
      ? previous.draftDisplayName
      : model.displayName,
    draftUserSelectable: previous && previous.draftUserSelectable !== previous.userSelectable
      ? previous.draftUserSelectable
      : model.userSelectable
  }
})
  } catch (error) {
    loadError.value = error.response?.data?.message || error.message || '读取模型列表失败'
  } finally {
    loading.value = false
  }
}

const testModel = async (row) => {
  if (busy.value) return
  testingModelId.value = row.id
  try {
    const { data } = await request.post('/assistant/admin/models/test', { modelId: row.id })
    if (data.code !== 200 || typeof data.data?.ok !== 'boolean') {
      throw new Error(data.message || '读取测试结果失败')
    }
    row.connectionCheck = data.data
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '模型连接测试失败')
  } finally {
    testingModelId.value = ''
  }
}
const saveModelSettings = async (row) => {
  if (busy.value || !settingsChanged(row)) return

  const displayName = row.draftDisplayName.trim()
  if (!displayName || displayName.length > 80) {
    ElMessage.warning('显示名称须为 1 到 80 个字符')
    return
  }

  const userSelectable = row.draftUserSelectable
  savingModelId.value = row.id
  try {
    const { data } = await request.put('/assistant/admin/models/settings', {
      modelId: row.id,
      displayName,
      userSelectable
    })
    if (data.code !== 200) {
      throw new Error(data.message || '保存模型设置失败')
    }

    row.displayName = displayName
    row.draftDisplayName = displayName
    row.userSelectable = userSelectable
    ElMessage.success('模型设置已保存')
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '保存模型设置失败')
  } finally {
    savingModelId.value = ''
  }
}
const updateDefaultModel = async (modelId) => {
  if (busy.value) return

  defaultUpdate.value = modelId
  try {
    const { data } = await request.put('/assistant/admin/models/default', { modelId })
    if (data.code !== 200 || data.data?.modelId !== modelId) {
      throw new Error(data.message || '保存默认模型失败')
    }

    ElMessage.success(modelId ? '系统默认模型已更新' : '已恢复 Agent 默认模型')
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '保存默认模型失败')
    return
  } finally {
    defaultUpdate.value = null
  }

  await loadModels(true)
}

async function copyInvocationTraceId(traceId) {
  try {
    await navigator.clipboard.writeText(traceId)
    ElMessage.success('已复制追踪 ID')
  } catch {
    await ElMessageBox.alert(traceId, '请手动复制追踪 ID', {
      confirmButtonText: '关闭'
    }).catch(() => {})
  }
}

function searchModelInvocations() {
  invocationTraceId.value = invocationTraceInput.value.trim()
  return openModelInvocations()
}

function openModelInvocations() {
  return loadModelInvocations(1)
}

async function loadModelInvocations(page) {
  const pending = { loading: true }
  invocationsPanel.value = pending
  try {
    const { data: result } = await request.get('/assistant/admin/model-invocations', {
                   params: {
        modelId: invocationModelId.value || undefined,
                status: invocationStatus.value,
               days: invocationDays.value,
                       traceId: invocationTraceId.value || undefined,
                        fallbackOnly: invocationFallbackOnly.value,
        page
      },
      timeout: 12000
    })
    if (invocationsPanel.value !== pending) return
    if (result?.code !== 200 || !Array.isArray(result.data?.items)) {
      throw new Error(result?.message || '无法读取模型调用记录')
    }
            invocationsPanel.value = { ...result.data, page }
  } catch (error) {
    if (invocationsPanel.value === pending) {
      invocationsPanel.value = {
        error: error.response?.data?.message || error.message || '无法读取模型调用记录'
      }
    }
  }
}
onMounted(loadModels)
</script>

<style scoped>
.model-test-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.model-test-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}

.model-test-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}


.invocation-trace-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.invocation-trace-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>