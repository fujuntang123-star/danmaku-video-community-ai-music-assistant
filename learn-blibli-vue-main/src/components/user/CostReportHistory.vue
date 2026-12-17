<template>
  <section aria-labelledby="cost-history-title">
    <div class="history-header">
      <h2 id="cost-history-title">成本评测历史</h2>
      <el-button :loading="loading" :disabled="loading" @click="refreshCostHistory">
        刷新
      </el-button>
    </div>
<div style="display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-bottom: 12px">
  <el-select
    v-model="selectedModelId"
    aria-label="评测模型"
    placeholder="选择评测模型"
    style="width: 240px; max-width: 100%"
    :disabled="startingRun || runStatus?.running"
  >
    <el-option
      v-for="model in evaluationModels"
      :key="model.id"
      :label="model.displayName"
      :value="model.id"
    />
  </el-select>
    <el-select
    v-model="costPromptVersion"
    aria-label="评测提示词版本"
    style="width: 230px; max-width: 100%"
    :loading="loadingCostPromptVersions"
    :disabled="loadingCostPromptVersions || startingRun || runStatus?.running"
  >
    <el-option label="使用当前已发布提示词" :value="0" />
    <el-option
      v-for="item in costPromptVersions"
      :key="item.version"
      :label="'v' + item.version + ' · ' + (costPromptStatusLabels[item.status] ?? item.status)"
      :value="item.version"
    />
  </el-select>
  <el-select
  v-model="runMode"
  aria-label="评测方式"
  style="width: 135px"
  :disabled="startingRun || runStatus?.running"
>
  <el-option label="真实评测" value="real" />
  <el-option label="模拟评测" value="simulation" />
</el-select>

<template v-if="runMode === 'simulation'">
  <span>每题预计输出 Token</span>
  <el-input-number
    v-model="expectedOutputTokens"
    aria-label="每题预计输出 Token"
    :min="1"
    :max="2147483647"
    :precision="0"
    :disabled="startingRun || runStatus?.running"
  />
</template>
  <el-button
    type="primary"
    :loading="startingRun || runStatus?.running"
       :disabled="invalidSimulationOutput || loadingCostPromptVersions || !selectedModelId || !runStatus || !!costRunError || startingRun || runStatus.running"
    @click="startCostRun"
  >
        {{ runMode === 'simulation' ? '开始模拟评测' : '开始成本评测' }}
  </el-button>
  <el-button @click="openCostCases">查看评测题库</el-button>
  <span v-if="runMode === 'real'">真实调用模型，会产生模型用量</span>
</div>

<p v-if="costRunError" role="alert">{{ costRunError }}，请点击「刷新」重试。</p>
<p v-else-if="runStatus?.running" role="status">
  正在进行{{ costReportModeLabel(runStatus.mode) }}（{{ runStatus.modelId }}）…
</p>
<p v-else-if="runStatus?.exitCode === 0" role="status">
  最近一次{{ costReportModeLabel(runStatus.mode) }}已完成（{{ runStatus.modelId }}）
</p>
<p v-else-if="runStatus?.exitCode != null" role="alert">
  评测失败（退出码 {{ runStatus.exitCode }}），请查看 Agent 日志。
</p>
    <p v-if="loading" role="status">正在读取成本评测报告…</p>
    <el-alert v-else-if="error" :title="error" type="error" :closable="false" show-icon />

    <el-table v-else :data="reports" row-key="reportName" empty-text="暂无成本评测报告">
      <el-table-column label="评测时间（北京时间）" min-width="190">
        <template #default="{ row }">
          {{ formatTime(row.generatedAt) }}
        </template>
      </el-table-column>
      <el-table-column prop="model" label="模型" min-width="130" />
      <el-table-column label="评测方式" width="105">
  <template #default="{ row }">
    {{ costReportModeLabel(row.mode) }}
  </template>
</el-table-column>
      <el-table-column prop="summary.case_count" label="用例数" width="80" />
      <el-table-column prop="summary.model_calls" label="模型调用" width="90" />
      <el-table-column label="输入 / 输出 Token" min-width="155">
        <template #default="{ row }">
          {{ row.summary.input_tokens }} / {{ row.summary.output_tokens }}
        </template>
      </el-table-column>
      <el-table-column prop="summary.estimated_cost" label="估算费用" min-width="110" />
            <el-table-column label="操作" width="100">
        <template #default="{ row }">
          <el-button link type="primary" @click="openReportDetail(row.reportName)">
            查看详情
          </el-button>
        </template>
      </el-table-column>
    </el-table>
        <el-form v-if="!loading && !error && reports.length" @submit.prevent="compareReports">
      <div class="history-header">
        <el-select
  v-model="comparisonMode"
  aria-label="对比方式"
  style="width: 165px"
  @change="comparisonPanel = null"
>
  <el-option label="同模型对比" value="same-model" />
  <el-option label="模型对比" value="cross-model" />
</el-select>
        <el-select
          v-model="baselineName"
          aria-label="基线报告"
          placeholder="选择基线报告"
          style="width: 230px"
          @change="comparisonPanel = null"
        >
          <el-option
            v-for="row in reports"
            :key="row.reportName"
            :label="`${row.model} · ${costReportModeLabel(row.mode)} · ${formatTime(row.generatedAt)}`"
            :value="row.reportName"
          />
        </el-select>
        <el-select
          v-model="currentName"
          aria-label="本次报告"
          placeholder="选择本次报告"
          style="width: 230px"
          @change="comparisonPanel = null"
        >
          <el-option
            v-for="row in reports"
            :key="row.reportName"
            :label="`${row.model} · ${costReportModeLabel(row.mode)} · ${formatTime(row.generatedAt)}`"
            :value="row.reportName"
          />
        </el-select>
        <el-button
          type="primary"
          native-type="submit"
          :loading="comparisonPanel?.loading"
          :disabled="!baselineName || !currentName"
        >
          对比报告
        </el-button>
      </div>
    </el-form>

    <el-alert
      v-if="comparisonPanel?.error"
      :title="comparisonPanel.error"
      type="error"
      :closable="false"
      show-icon
    />
    <template v-else-if="comparisonPanel?.rows">
      <p>基线 {{ comparisonPanel.baselineLabel }} · 本次 {{ comparisonPanel.currentLabel }}</p>
      <p>总估算费用 {{ comparisonPanel.total }} · 差额 {{ comparisonPanel.totalDelta }}</p>
      <el-table :data="comparisonPanel.rows" row-key="id">
        <el-table-column prop="id" label="用例" width="78" />
        <el-table-column prop="question" label="题目" min-width="180" />
        <el-table-column prop="versions" label="提示词版本" min-width="200" />
        <el-table-column prop="modelCalls" label="模型调用（基线 → 本次）" min-width="170" />
        <el-table-column prop="tokenDelta" label="输入 / 输出 Token 变化" min-width="175" />
        <el-table-column prop="cost" label="估算费用（基线 → 本次）" min-width="200" />
        <el-table-column prop="costDelta" label="费用差额" min-width="100" />
      </el-table>
    </template>
        <el-dialog
      :model-value="detailPanel !== null"
      title="成本评测详情"
      width="min(1080px, 94vw)"
      @update:model-value="detailPanel = $event ? detailPanel : null"
    >
      <template v-if="detailPanel">
        <el-alert
          v-if="detailPanel.error"
          :title="detailPanel.error"
          type="error"
          :closable="false"
          show-icon
        />
        <template v-else-if="detailPanel.report">
          <p v-if="detailPanel.report.mode === 'simulation'">
  模拟评测 · 输入按提示词和题目粗估 · 每题预计输出 {{ detailPanel.report.expectedOutputTokens }} Token
</p>
<p v-else>真实评测 · 用量来自执行记录</p>
          <p>
            每百万 Token 单价 · 输入 {{ detailPanel.report.inputPricePerMillion }} /
            输出 {{ detailPanel.report.outputPricePerMillion }}
          </p>
           <el-button @click="downloadCostReport">导出 JSON</el-button>
          <el-table :data="detailPanel.report.cases" row-key="id" empty-text="暂无用例">
            <el-table-column prop="id" label="用例" width="76" />
            <el-table-column prop="question" label="题目" min-width="220" />
            <el-table-column label="提示词版本" min-width="145">
              <template #default="{ row }">
                {{ row.promptVersion ?? '未记录' }}
              </template>
            </el-table-column>
            <el-table-column prop="strategy" label="策略" width="85" />
            <el-table-column prop="status" label="状态" width="90" />
            <el-table-column prop="modelCalls" label="调用次数" width="90" />
            <el-table-column label="输入 / 输出 Token" min-width="155">
              <template #default="{ row }">
                {{ row.inputTokens }} / {{ row.outputTokens }}
              </template>
            </el-table-column>
            <el-table-column prop="estimatedCost" label="估算费用" min-width="110" />
          </el-table>
        </template>
        <p v-else role="status">正在读取报告详情…</p>
      </template>
    </el-dialog>
    <el-dialog
  :model-value="costCasesPanel !== null"
  title="成本评测题库"
  width="min(720px, 94vw)"
  @update:model-value="!$event && closeCostCases()"
>
  <p v-if="costCasesPanel?.loading" role="status">正在读取题库…</p>
  <el-alert
    v-else-if="costCasesPanel?.error"
    :title="costCasesPanel.error"
    type="error"
    :closable="false"
  />
  <el-table
    v-else-if="costCasesPanel"
    :data="costCasesPanel.items"
    row-key="id"
    empty-text="暂无评测用例"
  >
    <el-table-column prop="id" label="用例" width="100" />
    <el-table-column prop="question" label="题目" min-width="220" />
    <el-table-column label="操作" width="140">
  <template #default="{ row }">
    <el-button link type="primary" :disabled="savingCostCase" @click="editCostCase(row)">
      编辑
    </el-button>
    <el-button
  link
  type="danger"
  :disabled="savingCostCase || costCasesPanel.items.length <= 1"
  @click="deleteCostCase(row)"
>
  删除
</el-button>
  </template>
</el-table-column>
  </el-table>
<div v-if="costCasesPanel?.items" style="margin-top: 12px">
  <p v-if="editingCostCaseId">正在编辑 {{ editingCostCaseId }}</p>
  <el-input
    v-model="newCostQuestion"
    type="textarea"
    :rows="2"
    maxlength="2000"
    show-word-limit
    aria-label="用例题目"
    placeholder="输入用例的题目"
    :disabled="savingCostCase"
  />
  <el-button
    type="primary"
    style="margin-top: 8px"
    :loading="savingCostCase"
    :disabled="savingCostCase || !newCostQuestion.trim()"
    @click="saveCostCase"
  >
    {{ editingCostCaseId ? '保存修改' : '新增用例' }}
  </el-button>
  <el-button v-if="editingCostCaseId" :disabled="savingCostCase" @click="resetCostCaseForm">
    取消编辑
  </el-button>
</div>
</el-dialog>
  </section>
</template>

<script setup>
import { ref, shallowRef, watch ,computed} from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useTokenStore } from '../../stores/token.js'
import request from '../../utils/request.js'

const tokenStore = useTokenStore()
const reports = ref([])
const loading = ref(false)
const error = ref('')
const detailPanel = shallowRef(null)
const costCasesPanel = shallowRef(null)
const newCostQuestion = ref('')
const editingCostCaseId = ref('')
const savingCostCase = ref(false)
const baselineName = ref('')
const currentName = ref('')
const comparisonMode = ref('same-model')
const comparisonPanel = shallowRef(null)
let requestId = 0
const costRunsUrl = '/assistant/admin/cost-runs'
const evaluationModels = ref([])
const selectedModelId = ref('')
const runMode = ref('real')
const expectedOutputTokens = ref(300)
const invalidSimulationOutput = computed(() =>
  runMode.value === 'simulation' && (
    !Number.isInteger(expectedOutputTokens.value) ||
    expectedOutputTokens.value < 1 ||
    expectedOutputTokens.value > 2147483647
  )
)
const costPromptVersion = ref(0)
const costPromptVersions = ref([])
const loadingCostPromptVersions = ref(false)
const costPromptStatusLabels = {
  draft: '草稿',
  published: '已发布',
  inactive: '已停用'
}
const runStatus = ref(null)
const startingRun = ref(false)
const costRunError = ref('')
let costRunSession
let costRunTimer
const timeFormatter = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  dateStyle: 'medium',
  timeStyle: 'medium'
})
function costReportModeLabel(mode) {
  return mode === 'simulation' ? '模拟评测' : '真实评测'
}

function formatTime(value) {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : timeFormatter.format(date)
}

async function loadReports() {
  const id = ++requestId
    baselineName.value = ''
  currentName.value = ''
  comparisonPanel.value = null
  error.value = ''
  loading.value = Boolean(tokenStore.token)
  if (!tokenStore.token) return

  try {
    const { data: result } = await request.get('/assistant/admin/cost-reports', {
      params: { limit: 10 }
    })
    if (id !== requestId) return

    if (result?.code !== 200 || !Array.isArray(result.data?.items)) {
      throw new Error(result?.message || '无法读取成本评测报告')
    }
    reports.value = result.data.items
  } catch (cause) {
    if (id === requestId) {
      error.value = cause.response?.data?.message || cause.message || '无法读取成本评测报告'
    }
  } finally {
    if (id === requestId) loading.value = false
  }
}
async function fetchCostReport(reportName) {
  const { data: result } = await request.get(
    '/assistant/admin/cost-reports/' + encodeURIComponent(reportName)
  )
  if (result?.code !== 200 || !Array.isArray(result.data?.cases)) {
    throw new Error(result?.message || '无法读取成本评测详情')
  }
  return result.data
}

async function openReportDetail(reportName) {
  const pending = { report: null, error: '' }
  detailPanel.value = pending

  try {
    const report = await fetchCostReport(reportName)
    if (detailPanel.value === pending) {
      detailPanel.value = { report, error: '' }
    }
  } catch (cause) {
    if (detailPanel.value === pending) {
      detailPanel.value = { report: null, error: reportError(cause) }
    }
  }
}
function downloadCostReport() {
  const report = detailPanel.value?.report
  if (!report?.summary) {
    ElMessage.error('报告数据不完整，请重新打开详情')
    return
  }

  const payload = {
    generated_at: report.generatedAt,
    dataset: report.dataset,
    provider: report.provider,
    model: report.model,
    input_price_per_million: report.inputPricePerMillion,
    output_price_per_million: report.outputPricePerMillion,
    summary: report.summary,
    cases: report.cases
  }
  if (report.mode === 'simulation') {
    payload.mode = 'simulation'
    payload.input_tokens_basis = report.inputTokensBasis
    payload.expected_output_tokens = report.expectedOutputTokens
  }
  const file = new Blob([JSON.stringify(payload, null, 2) + '\n'], {
    type: 'application/json;charset=utf-8'
  })
  const url = URL.createObjectURL(file)
  const link = document.createElement('a')
  link.href = url
  link.download = report.reportName
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
function reportError(cause) {
  return cause.response?.data?.message || cause.message || '无法读取成本评测详情'
}

function costDifference(before, after) {
  const [oldWhole, oldFraction = ''] = before.split('.')
  const [newWhole, newFraction = ''] = after.split('.')
  const scale = Math.max(oldFraction.length, newFraction.length)
  const oldUnits = BigInt(oldWhole + oldFraction.padEnd(scale, '0'))
  const newUnits = BigInt(newWhole + newFraction.padEnd(scale, '0'))
  const delta = newUnits - oldUnits
  if (delta === BigInt(0)) return '0'

  const negative = delta < BigInt(0)
  const digits = (negative ? -delta : delta).toString().padStart(scale + 1, '0')
  const amount = scale ? digits.slice(0, -scale) + '.' + digits.slice(-scale) : digits
  return (negative ? '-' : '+') + amount
}

function signed(value) {
  return value > 0 ? '+' + value : String(value)
}

async function compareReports() {
  const pending = { loading: true }
  comparisonPanel.value = pending

  try {
    const baseline = reports.value.find(row => row.reportName === baselineName.value)
    const current = reports.value.find(row => row.reportName === currentName.value)
    if (!baseline || !current) throw new Error('请选择两份报告')
        const baselineMode = baseline.mode ?? 'real'
    const currentMode = current.mode ?? 'real'
    if (baselineMode !== currentMode) {
      throw new Error('请选择评测方式相同的两份报告')
    }
const crossModel = comparisonMode.value === 'cross-model'
const sameModel = baseline.provider === current.provider && baseline.model === current.model

if (crossModel && sameModel) {
  throw new Error('模型对比需要选择两个不同的模型')
}
if (!crossModel && !sameModel) {
  throw new Error('同模型对比需要使用同一服务商和模型')
}
    const beforeRequest = fetchCostReport(baseline.reportName)
    const afterRequest = baseline === current ? beforeRequest : fetchCostReport(current.reportName)
    const [before, after] = await Promise.all([beforeRequest, afterRequest])
    if (comparisonPanel.value !== pending) return
    if (baselineMode === 'simulation' && (
      before.inputTokensBasis !== after.inputTokensBasis ||
      before.expectedOutputTokens !== after.expectedOutputTokens
    )) {
      throw new Error('模拟报告需要使用相同的输入估算方式和预计输出量')
    }
if (
  !crossModel && (
    costDifference(before.inputPricePerMillion, after.inputPricePerMillion) !== '0' ||
    costDifference(before.outputPricePerMillion, after.outputPricePerMillion) !== '0'
  )
) {
  throw new Error('同模型对比需要使用相同的输入和输出单价')
}

    const currentCases = new Map(after.cases.map(row => [row.id, row]))
    if (
      !before.cases.length ||
      before.cases.length !== after.cases.length ||
      currentCases.size !== after.cases.length ||
      new Set(before.cases.map(row => row.id)).size !== before.cases.length ||
      before.cases.some(row => currentCases.get(row.id)?.question !== row.question)
    ) {
      throw new Error('两份报告需要使用相同的用例 ID 和题目')
    }
if (crossModel && before.cases.some(row =>
  !row.promptVersion || row.promptVersion === 'none' ||
  row.promptVersion !== currentCases.get(row.id)?.promptVersion
)) {
  throw new Error('模型对比需要每道题使用相同且已记录的提示词版本')
}
    const rows = before.cases.map(row => {
      const next = currentCases.get(row.id)
      return {
        id: row.id,
        question: row.question,
        versions: (row.promptVersion ?? '未记录') + ' → ' + (next.promptVersion ?? '未记录'),
        modelCalls: row.modelCalls + ' → ' + next.modelCalls,
        tokenDelta: signed(next.inputTokens - row.inputTokens) + ' / ' +
          signed(next.outputTokens - row.outputTokens),
        cost: row.estimatedCost + ' → ' + next.estimatedCost,
        costDelta: costDifference(row.estimatedCost, next.estimatedCost)
      }
    })

    const oldTotal = baseline.summary.estimated_cost
    const newTotal = current.summary.estimated_cost
    comparisonPanel.value = {
      rows,
      baselineLabel: `${baseline.model}（${baseline.provider}，输入 ${before.inputPricePerMillion} / 输出 ${before.outputPricePerMillion}）`,
currentLabel: `${current.model}（${current.provider}，输入 ${after.inputPricePerMillion} / 输出 ${after.outputPricePerMillion}）`,
      total: oldTotal + ' → ' + newTotal,
      totalDelta: costDifference(oldTotal, newTotal)
    }
  } catch (cause) {
    if (comparisonPanel.value === pending) {
      comparisonPanel.value = { error: reportError(cause) }
    }
  }
}
async function loadCostPromptVersions(signal) {
  if (loadingCostPromptVersions.value) return
  loadingCostPromptVersions.value = true
  try {
    const { data: result } = await request.get('/assistant/admin/prompts', {
      signal, timeout: 12000
    })
    if (signal.aborted) return
    if (result?.code !== 200 || !Array.isArray(result.data)) {
      throw new Error(result?.message || '无法读取提示词版本')
    }

    costPromptVersions.value = result.data
    if (!costPromptVersions.value.some(item => item.version === costPromptVersion.value)) {
      costPromptVersion.value = 0
    }
  } catch (cause) {
    if (!signal.aborted) {
      costPromptVersions.value = []
      costPromptVersion.value = 0
      ElMessage.error(cause.response?.data?.message || cause.message || '无法读取提示词版本')
    }
  } finally {
    if (!signal.aborted) loadingCostPromptVersions.value = false
  }
}

function resetCostCaseForm() {
  editingCostCaseId.value = ''
  newCostQuestion.value = ''
}

function closeCostCases() {
  costCasesPanel.value = null
  resetCostCaseForm()
}

function editCostCase(row) {
  editingCostCaseId.value = row.id
  newCostQuestion.value = row.question
}

async function deleteCostCase(row) {
  const signal = costRunSession?.signal
  const panel = costCasesPanel.value
  if (!signal || signal.aborted || savingCostCase.value || !panel?.items || panel.items.length <= 1) {
    return
  }

  savingCostCase.value = true
  try {
    const confirmed = await ElMessageBox.confirm(
      `删除 ${row.id}「${row.question}」？后续评测将跳过这道题。`,
      '删除评测用例',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    ).then(() => true, () => false)
    if (!confirmed || signal.aborted || costCasesPanel.value !== panel) return

    const { status, data: result } = await request.delete('/assistant/admin/cost-cases', {
      params: { caseId: row.id },
      signal,
      timeout: 12000
    })
    if (signal.aborted) return
    if (status !== 200 || result?.code !== 200 || result.data?.id !== row.id) {
      throw new Error(result?.message || '无法删除评测用例')
    }

    if (editingCostCaseId.value === row.id) resetCostCaseForm()
    ElMessage.success(`已删除用例 ${row.id}`)
    if (costCasesPanel.value) await openCostCases()
  } catch (cause) {
    if (!signal.aborted) {
      ElMessage.error(cause.response?.data?.message || cause.message || '无法删除评测用例')
    }
  } finally {
    if (!signal.aborted) savingCostCase.value = false
  }
}

async function saveCostCase() {
  const signal = costRunSession?.signal
  const caseId = editingCostCaseId.value
  const question = newCostQuestion.value.trim()
  if (!signal || signal.aborted || savingCostCase.value || !costCasesPanel.value?.items || !question) {
    return
  }

  savingCostCase.value = true
  try {
    const options = { signal, timeout: 12000 }
    const url = '/assistant/admin/cost-cases'
    const response = caseId
      ? await request.put(url, { caseId, question }, options)
      : await request.post(url, { question }, options)
    if (signal.aborted) return

    const { status, data: result } = response
    if (status !== (caseId ? 200 : 201) || result?.code !== 200 ||
        typeof result.data?.id !== 'string' || (caseId && result.data.id !== caseId)) {
      throw new Error(result?.message || '无法保存评测用例')
    }

    resetCostCaseForm()
    ElMessage.success(caseId ? `已保存用例 ${caseId}` : `已新增用例 ${result.data.id}`)
    if (costCasesPanel.value) await openCostCases()
  } catch (cause) {
    if (!signal.aborted) {
      ElMessage.error(cause.response?.data?.message || cause.message || '无法保存评测用例')
    }
  } finally {
    if (!signal.aborted) savingCostCase.value = false
  }
}

async function openCostCases() {
  const signal = costRunSession?.signal
  if (!signal || signal.aborted) return

  const pending = { loading: true }
  costCasesPanel.value = pending
  try {
    const { data: result } = await request.get('/assistant/admin/cost-cases', {
      signal, timeout: 12000
    })
    if (signal.aborted || costCasesPanel.value !== pending) return
    if (result?.code !== 200 || !Array.isArray(result.data?.items)) {
      throw new Error(result?.message || '无法读取成本评测题库')
    }

    costCasesPanel.value = { items: result.data.items }
  } catch (cause) {
    if (!signal.aborted && costCasesPanel.value === pending) {
      costCasesPanel.value = {
        error: cause.response?.data?.message || cause.message || '无法读取成本评测题库'
      }
    }
  }
}
async function refreshCostHistory() {
  void loadReports()
  const signal = costRunSession?.signal
  if (!signal || signal.aborted || startingRun.value) return

  runStatus.value = null
  costRunError.value = ''
  clearTimeout(costRunTimer)
  void loadCostPromptVersions(signal)
  try {
    const { data: result } = await request.get('/assistant/admin/models', {
      signal,
      timeout: 12000
    })
    if (signal.aborted) return
    if (result?.code !== 200 || !Array.isArray(result.data)) {
      throw new Error(result?.message || '无法读取评测模型')
    }

    const models = result.data.filter(model =>
      model.inputPricePerMillion != null && model.outputPricePerMillion != null
    )
    evaluationModels.value = models
    if (!models.some(model => model.id === selectedModelId.value)) {
      selectedModelId.value = models.find(model => model.default)?.id || models[0]?.id || ''
    }
    await checkCostRun(signal)
  } catch (cause) {
    if (!signal.aborted) costRunError.value = reportError(cause)
  }
}

async function checkCostRun(signal) {
  try {
    const { data: result } = await request.get(costRunsUrl, { signal, timeout: 12000 })
    if (signal.aborted) return
    if (result?.code !== 200 || typeof result.data?.running !== 'boolean') {
      throw new Error(result?.message || '无法读取评测状态')
    }

    const wasRunning = runStatus.value?.running
    runStatus.value = result.data

    if (result.data.running) {
      costRunTimer = setTimeout(() => void checkCostRun(signal), 2000)
    } else if (wasRunning && result.data.exitCode === 0) {
      void loadReports()
    }
  } catch (cause) {
    if (!signal.aborted) costRunError.value = reportError(cause)
  }
}

async function startCostRun() {
  const signal = costRunSession?.signal
  const modelId = selectedModelId.value
  if (!signal || signal.aborted || !modelId || !runStatus.value ||
            runStatus.value.running || startingRun.value ||
            loadingCostPromptVersions.value || invalidSimulationOutput.value || costRunError.value) return

  startingRun.value = true
  try {
        const payload = { modelId }
    if (costPromptVersion.value !== 0) {
      payload.promptVersion = costPromptVersion.value
    }
       const mode = runMode.value
    const url = mode === 'simulation' ? costRunsUrl + '/simulation' : costRunsUrl
    if (mode === 'simulation') payload.expectedOutputTokens = expectedOutputTokens.value
    const { status, data: result } = await request.post(url, payload, {
      signal,
      timeout: 12000
    })
    if (signal.aborted) return
    if (status !== 202 || result?.code !== 200 || result.data?.accepted !== true) {
      throw new Error(result?.message || '无法启动成本评测')
    }

        runStatus.value = { running: true, modelId, exitCode: null, mode }
  } catch (cause) {
    if (!signal.aborted) ElMessage.error(reportError(cause))
  } finally {
    if (!signal.aborted) {
      await checkCostRun(signal)
      if (!signal.aborted) startingRun.value = false
    }
  }
}
watch(() => tokenStore.token, (token, _previousToken, onCleanup) => {
  reports.value = []
  detailPanel.value = null
    closeCostCases()
  savingCostCase.value = false
  evaluationModels.value = []
  selectedModelId.value = ''
    runMode.value = 'real'
  expectedOutputTokens.value = 300
  costPromptVersion.value = 0
  costPromptVersions.value = []
  loadingCostPromptVersions.value = false
  runStatus.value = null
  startingRun.value = false
  costRunError.value = ''

  if (!token) {
    costRunSession = null
    void loadReports()
    return
  }

  const session = new AbortController()
  costRunSession = session
  onCleanup(() => {
    session.abort()
    clearTimeout(costRunTimer)
  })

  void refreshCostHistory()
}, { immediate: true, flush: 'sync' })
</script>

<style scoped>
.history-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.history-header h2 {
  margin: 0;
}
</style>