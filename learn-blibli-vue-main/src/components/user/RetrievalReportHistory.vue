<template>
  <section aria-labelledby="retrieval-history-title">
    <div class="history-header">
            <h2 id="retrieval-history-title">检索评测历史</h2>
      <RetrievalCaseManager />
            <el-button :loading="loading || runsLoading" @click="refreshHistory">
        刷新
      </el-button>
    </div>

    <p v-if="loading" role="status">正在读取评测报告…</p>
    <el-alert v-else-if="error" :title="error" type="error" :closable="false" />
    <el-table v-else :data="reports" row-key="reportName" empty-text="暂无评测报告">
      <el-table-column label="评测时间（北京时间）" min-width="190">
        <template #default="{ row }">
          {{ timeFormatter.format(new Date(row.generatedAt)) }}
        </template>
      </el-table-column>

      <el-table-column label="检索类型" min-width="100">
        <template #default="{ row }">
          {{ row.kind === 'hybrid' ? '混合检索' : '向量检索' }}
        </template>
      </el-table-column>

      <el-table-column label="评测结果" min-width="210">
        <template #default="{ row }">
          <span v-if="row.kind === 'hybrid'">
            通过 {{ row.summary.passed_cases }}/{{ row.summary.total_cases }}
          </span>
          <span v-else>
            Hit@1 {{ row.summary.hit_at_1 }}/{{ row.summary.total_cases }}，
            Hit@{{ row.topK }} {{ row.summary.hit_at_k }}/{{ row.summary.total_cases }}
          </span>
        </template>
      </el-table-column>
            <el-table-column label="操作" width="110">
        <template #default="{ row }">
          <el-button link type="primary" @click="openReportDetail(row.reportName)">
            查看详情
          </el-button>
        </template>
      </el-table-column>
    </el-table>
        <section class="regression-history" aria-labelledby="retrieval-index-title">
      <div class="history-header">
        <h3 id="retrieval-index-title">向量索引</h3>
        <el-button type="primary"
                   :disabled="!indexStatus || indexBusy || indexStatus.rebuild.state === 'running'"
                   @click="startIndexRebuild">
          重建索引
        </el-button>
        <el-button :loading="indexBusy" @click="loadIndexStatus">刷新状态</el-button>
      </div>
      <el-alert v-if="indexError" :title="indexError" type="error" :closable="false" />
      <template v-if="indexStatus">
        <p>索引{{ indexStatus.index.indexReady ? '就绪' : '尚未建立' }} · {{ indexStatus.index.documentCount }} 首歌曲</p>
        <p role="status">{{ indexStateLabels[indexStatus.rebuild.state] }}</p>
        <p v-if="indexStatus.rebuild.completedAt">
          结束时间 {{ timeFormatter.format(new Date(indexStatus.rebuild.completedAt)) }}
        </p>
        <el-alert v-if="indexStatus.rebuild.error" :title="indexStatus.rebuild.error"
                  type="error" :closable="false" />
      </template>
    </section>
        <section class="regression-history" aria-labelledby="regression-history-title">
            <div class="history-header">
        <h3 id="regression-history-title">回归运行记录</h3>
        <el-button
          type="primary"
          :loading="startingRun || regressionRunning"
          :disabled="runsLoading"
          @click="startRegressionRun"
        >
          {{ regressionRunning ? '回归检查运行中' : '开始回归检查' }}
        </el-button>
      </div>
      <el-alert v-if="startError" :title="startError" type="error" :closable="false" />
      <p v-if="regressionMessage" role="status">{{ regressionMessage }}</p>
            <el-alert
        v-if="latestRunAlert"
        :title="latestRunAlert.title"
        :type="latestRunAlert.type"
        :closable="false"
        show-icon
      >
        <span class="run-alert-line">
          完成时间 {{ timeFormatter.format(new Date(latestRunAlert.finishedAt)) }}
        </span>
        <span v-for="suite in latestRunAlert.issues" :key="suite.kind" class="run-alert-line">
          {{ suite.label }}：{{ runStatusLabels[suite.status] }}
          <el-button
            v-if="suite.currentReport"
            link
            type="primary"
            @click="openReportDetail(suite.currentReport, suite.label + ' · 本次报告')"
          >
            查看{{ suite.label }}报告
          </el-button>
                    <el-button
            v-if="suite.status === 'failed' && suite.currentReport && suite.baselineReport"
            link
            type="primary"
            @click="openReportDetail(
              suite.currentReport,
              suite.label + ' · 报告对比',
              suite.baselineReport,
              { onlyRegressions: true }
            )"
          >
            查看退步用例
          </el-button>
        </span>
      </el-alert>
                 <div v-if="runs.length && !runsError" class="run-filters">
        <el-select v-model="runStatusFilter" aria-label="筛选回归结果" style="width: 160px">
          <el-option label="全部结果" value="all" />
          <el-option
            v-for="(label, status) in runStatusLabels"
            :key="status"
            :label="label"
            :value="status"
          />
        </el-select>

        <el-select v-model="runTriggerFilter" aria-label="筛选触发方式" style="width: 160px">
          <el-option label="全部触发方式" value="all" />
          <el-option
            v-for="(label, trigger) in runTriggerLabels"
            :key="trigger"
            :label="label"
            :value="trigger"
          />
          <el-option label="未记录" value="unrecorded" />
        </el-select>
                <el-select
          v-model="runLimit"
          aria-label="回归历史范围"
          :disabled="runsLoading || startingRun"
          style="width: 160px"
          @change="pollRegressionRun"
        >
          <el-option label="最近 10 条" :value="10" />
          <el-option label="最近 25 条" :value="25" />
          <el-option label="最近 50 条" :value="50" />
        </el-select>
      </div>
      <p v-if="runsLoading && !runs.length" role="status">正在读取回归运行记录…</p>

      <el-alert v-else-if="runsError" :title="runsError" type="error" :closable="false" />
            <el-table
        v-else
        :data="filteredRuns"
        row-key="runName"
        :empty-text="runs.length ? '没有符合条件的回归记录' : '暂无回归运行记录'"
      >
        <el-table-column label="完成时间（北京时间）" min-width="190">
          <template #default="{ row }">
            {{ timeFormatter.format(new Date(row.generatedAt)) }}
          </template>
        </el-table-column>
        <el-table-column label="触发方式" width="110">
          <template #default="{ row }">
            {{ runTriggerLabels[row.trigger] ?? '未记录' }}
          </template>
        </el-table-column>
               <el-table-column label="整体结果" width="155">
          <template #default="{ row }">
            <div>{{ runStatusLabels[row.status] ?? row.status }}</div>
            <div v-if="row.acknowledgedAt"
                 :title="timeFormatter.format(new Date(row.acknowledgedAt))">
              告警已确认
            </div>
            <el-button v-else-if="row.alertStatus" link type="warning"
                       :loading="acknowledgingRun === row.runName"
                       :disabled="!!acknowledgingRun || runsLoading"
                       @click="confirmRunAlert(row.runName)">
              确认告警
            </el-button>
          </template>
        </el-table-column>

        <el-table-column
          v-for="suite in regressionSuites"
          :key="suite.kind"
          :label="suite.label"
          min-width="150"
        >
          <template #default="{ row }">
            <span>
              {{ runStatusLabels[row.suites[suite.kind].status] ?? row.suites[suite.kind].status }}
            </span>
                       <div v-if="row.suites[suite.kind].currentReport || row.suites[suite.kind].baselineReport">
              <el-button
                v-if="row.suites[suite.kind].currentReport"
                link
                type="primary"
                @click="openReportDetail(row.suites[suite.kind].currentReport, suite.label + ' · 本次报告')"
              >
                本次报告
              </el-button>
              <el-button
                v-if="row.suites[suite.kind].baselineReport"
                link
                type="primary"
                @click="openReportDetail(row.suites[suite.kind].baselineReport, suite.label + ' · 基线报告')"
              >
                基线报告
              </el-button>
                            <el-button
                               v-if="row.suites[suite.kind].baselineReport && row.suites[suite.kind].currentReport && ['passed', 'failed'].includes(row.suites[suite.kind].status)"
                link
                type="primary"
                @click="openReportDetail(
                  row.suites[suite.kind].currentReport,
                  suite.label + ' · 报告对比',
                  row.suites[suite.kind].baselineReport
                )"
              >
                对比结果
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </section>
            <el-dialog
      v-model="detailVisible"
      :title="detailPanel?.title ?? '评测报告详情'"
      width="min(860px, 92vw)"
    >
      <p v-if="detailPanel?.report" style="overflow-wrap: anywhere">
        {{ detailPanel.report.reportName }}
      </p>
            <p v-if="detailPanel?.baseline" style="overflow-wrap: anywhere">
        基线 {{ detailPanel.baseline.reportName }}
      </p>
            <el-checkbox v-if="detailPanel?.baseline" v-model="detailPanel.onlyRegressions">
        只看退步用例（{{ regressedCases.length }}）
      </el-checkbox>
      <p v-if="detailPanel?.loading" role="status">正在读取报告详情…</p>
      <el-alert
        v-else-if="detailPanel?.error"
        :title="detailPanel.error"
        type="error"
        :closable="false"
      />
      <el-table
        v-else-if="detailPanel?.report"
        :data="visibleReportCases"
        row-key="id"
        max-height="440"
        :empty-text="detailPanel.onlyRegressions ? '没有退步用例' : '这份报告没有用例'"
      >
        <el-table-column prop="id" label="用例" width="80" />

        <el-table-column label="查询内容" min-width="220">
          <template #default="{ row }">
            <div>{{ row.query ?? row.semantic_query }}</div>
            <div v-if="row.keyword_query">关键词：{{ row.keyword_query }}</div>
          </template>
        </el-table-column>

        <el-table-column label="预期歌曲 ID" min-width="115">
          <template #default="{ row }">
            {{ JSON.stringify(row.expected_audio_ids ?? [row.expected_audio_id]) }}
          </template>
        </el-table-column>

        <el-table-column label="实际歌曲 ID" min-width="115">
          <template #default="{ row }">
                        <div v-if="detailPanel.baseline">
              基线：{{ JSON.stringify(detailPanel.baselineCases.get(row.id)?.retrieved_audio_ids) ?? '未记录' }}
            </div>
            <div>
              <span v-if="detailPanel.baseline">本次：</span>{{ JSON.stringify(row.retrieved_audio_ids) }}
            </div>
                        <template v-if="detailPanel.report.kind === 'hybrid'">
              <div>关键词检索：{{ formatSourceStatus(row.source_status?.keyword) }}</div>
              <div>语义检索：{{ formatSourceStatus(row.source_status?.semantic) }}</div>
            </template>
          </template>
        </el-table-column>

                <el-table-column v-if="detailPanel.baseline" label="基线结果" width="100">
          <template #default="{ row }">
            {{ formatCaseResult(detailPanel.baselineCases.get(row.id), detailPanel.report.kind) }}
          </template>
        </el-table-column>

        <el-table-column :label="detailPanel.baseline ? '本次结果' : '结果'" width="100">
          <template #default="{ row }">
            {{ formatCaseResult(row, detailPanel.report.kind) }}
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '../../utils/request.js'
import RetrievalCaseManager from './RetrievalCaseManager.vue'

const reports = ref([])
const loading = ref(false)
const error = ref('')
const timeFormatter = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  dateStyle: 'short',
  timeStyle: 'medium',
  hourCycle: 'h23'
})

async function loadReports() {
  if (loading.value) return

  loading.value = true
  error.value = ''

  try {
    // 复用登录请求工具，由 8080 校验管理员权限并读取最近 10 份报告。
    const { data: result } = await request.get('/assistant/admin/retrieval-reports', {
      params: { limit: 10 }
    })
    if (result?.code !== 200 || !Array.isArray(result.data?.items)) {
      throw new Error(result?.message || '评测报告读取失败')
    }
    reports.value = result.data.items
  } catch (cause) {
    error.value = cause.response?.data?.message || cause.message || '评测报告读取失败'
  } finally {
    loading.value = false
  }
}

const detailPanel = ref(null)
const detailVisible = computed({
  get: () => detailPanel.value !== null,
  set: (visible) => {
    if (!visible) detailPanel.value = null
  }
})

async function fetchReportDetail(reportName) {
  const { data: result } = await request.get(
    `/assistant/admin/retrieval-reports/${encodeURIComponent(reportName)}`
  )
  if (result?.code !== 200 || !Array.isArray(result.data?.cases)) {
    throw new Error(result?.message || '读取报告详情失败')
  }
  return result.data
}
const regressedCases = computed(() => {
  const panel = detailPanel.value
  if (!panel?.report || !panel.baseline) return []

  return panel.report.cases.filter(row => {
    const before = panel.baselineCases.get(row.id)
    if (!before) return false

    if (panel.report.kind === 'hybrid') {
      return before.passed === true && row.passed === false
    }

    // 未命中视为排在所有已命中的结果之后。
    return (row.expected_rank ?? Infinity) > (before.expected_rank ?? Infinity)
  })
})

const visibleReportCases = computed(() => {
  const panel = detailPanel.value
  return panel?.onlyRegressions
    ? regressedCases.value
    : (panel?.report?.cases ?? [])
})

function formatSourceStatus(status) {
  if (status === 'available') return '可用'
  if (status === 'unavailable') return '不可用'
  return '未记录'
}
function formatCaseResult(row, kind) {
  if (!row) return '—'
  if (kind === 'hybrid') return row.passed ? '通过' : '未通过'
  return row.expected_rank == null ? '未命中' : `第 ${row.expected_rank} 名`
}

async function openReportDetail(
  reportName,
  title = '评测报告详情',
  baselineName = null,
  { onlyRegressions = false } = {}
) {
  const panel = reactive({
    title,
    loading: true,
    error: '',
    report: null,
    baseline: null,
    onlyRegressions,
    baselineCases: new Map()
  })
  detailPanel.value = panel

  try {
    const [report, baseline] = await Promise.all([
      fetchReportDetail(reportName),
      baselineName ? fetchReportDetail(baselineName) : null
    ])
    if (baseline && baseline.kind !== report.kind) {
      throw new Error('两份报告的检索类型不同')
    }

    panel.report = report
    if (baseline) {
      panel.baseline = baseline
      panel.baselineCases = new Map(baseline.cases.map(row => [row.id, row]))
    }
  } catch (cause) {
    panel.error = cause.response?.data?.message || cause.message || '读取报告详情失败'
  } finally {
    panel.loading = false
  }
}
const runs = ref([])
const runLimit = ref(10)
const runStatusFilter = ref('all')
const runTriggerFilter = ref('all')

const filteredRuns = computed(() => runs.value.filter(run => {
  const trigger = Object.hasOwn(runTriggerLabels, run.trigger)
    ? run.trigger
    : 'unrecorded'

  return (runStatusFilter.value === 'all' || run.status === runStatusFilter.value) &&
    (runTriggerFilter.value === 'all' || trigger === runTriggerFilter.value)
}))
const runsLoading = ref(false)
const runsError = ref('')

const regressionUrl = '/assistant/admin/regression-runs'
const startingRun = ref(false)
const startError = ref('')
const regressionRunning = ref(false)
const regressionExitCode = ref(null)
let pollTimer
let disposed = false

const regressionMessage = computed(() => {
  if (runsError.value) return ''
  if (regressionRunning.value) return '正在检查向量检索和混合检索…'
  if (regressionExitCode.value === 0) return '本次回归检查通过。'
  if (regressionExitCode.value === 1) return '本次回归检查未通过，请查看报告。'
    if (regressionExitCode.value === 3) {
    return '本次报告已生成。题库或 Top-K 与基线不同，未进行基线对比。'
  }
  if (regressionExitCode.value !== null) return '本次回归检查运行出错。'
  return ''
})
const runTriggerLabels = {
  manual: '手动启动',
  scheduled: '定时任务',
  cli: '命令行'
}
const runStatusLabels = {
  passed: '通过',
  failed: '未通过',
  error: '运行出错',
  baseline_mismatch: '题库与基线不同'
}

const regressionSuites = [
  { kind: 'rag', label: '向量检索' },
  { kind: 'hybrid', label: '混合检索' }
]
const latestRunAlert = computed(() => {
  // 接口按完成时间倒序返回，第一条是最近保存的回归结果。
  const latest = runs.value[0]
    if (!latest?.alertStatus || latest.acknowledgedAt || runsError.value) return null

  // 只列出有问题的检索组。有逐题报告时，模板会显示查看按钮。
  const issues = regressionSuites
    .map(({ kind, label }) => ({ ...latest.suites[kind], kind, label }))
    .filter(({ status }) => status === 'failed' || status === 'error')

    const hasError = latest.alertStatus === 'error'
  return {
    title: hasError ? '最近一次回归检查运行出错' : '最近一次回归检查未通过',
    type: hasError ? 'error' : 'warning',
    finishedAt: latest.generatedAt,
    issues
  }
})
async function loadRegressionRuns() {
  if (runsLoading.value || disposed) return false

  clearTimeout(pollTimer)
  runsLoading.value = true
  runsError.value = ''

  try {
    const { data: result } = await request.get(regressionUrl, {
            params: { limit: runLimit.value },
      timeout: 12000
    })
    if (disposed) return false

    const data = result?.data
    if (result?.code !== 200 || !Array.isArray(data?.items) || typeof data.running !== 'boolean') {
      throw new Error(result?.message || '回归运行记录读取失败')
    }

    // 从运行中变成已结束时，调用方会刷新逐份报告的列表。
    const finished = regressionRunning.value && !data.running
    runs.value = data.items
    regressionRunning.value = data.running
    regressionExitCode.value = data.exitCode ?? null

    // 等当前请求完成后再安排下一次查询，避免请求堆积。
    if (data.running) pollTimer = setTimeout(pollRegressionRun, 2000)
    return finished
  } catch (cause) {
    if (!disposed) {
      const message = cause.response?.data?.message || cause.message || '读取回归状态失败'
      runsError.value = `${message}。请点击「刷新」重试。`
    }
    return false
  } finally {
    runsLoading.value = false
  }
}
const acknowledgingRun = ref('')

async function confirmRunAlert(runName) {
  if (disposed || acknowledgingRun.value) return
  acknowledgingRun.value = runName
  try {
    const { data } = await request.put(
      regressionUrl + '/' + encodeURIComponent(runName) + '/acknowledge',
      undefined, { timeout: 12000 }
    )
    const confirmedAt = data?.data?.acknowledgedAt
    if (data?.code !== 200 || data.data.runName !== runName || !confirmedAt) {
      throw new Error(data?.message || '告警确认失败')
    }

    if (!disposed) {
      runs.value = runs.value.map(row => row.runName === runName
        ? { ...row, acknowledgedAt: confirmedAt }
        : row)
      ElMessage.success('告警已确认')
    }
  } catch (cause) {
    if (!disposed) {
      ElMessage.error(cause.response?.data?.message || cause.message || '告警确认失败')
    }
  } finally {
    acknowledgingRun.value = ''
  }
}

async function pollRegressionRun() {
  if (await loadRegressionRuns() && !disposed) await loadReports()
}

async function startRegressionRun() {
  if (disposed || startingRun.value || regressionRunning.value || runsLoading.value) return

  startingRun.value = true
  startError.value = ''
  try {
    const { status, data } = await request.post(regressionUrl, undefined, { timeout: 12000 })
    if (status !== 202 || data?.data?.accepted !== true) {
      throw new Error('回归启动未得到确认')
    }
  } catch (cause) {
    // 遇到 409 时，继续查看已经在运行的那次检查。
    if (cause.response?.status !== 409) {
      startError.value = cause.response?.data?.message || cause.message || '启动回归检查失败'
      return
    }
  } finally {
    startingRun.value = false
  }

  if (disposed) return
  regressionRunning.value = true
  regressionExitCode.value = null
  await pollRegressionRun()
}

async function refreshHistory() {
  if (startingRun.value || runsLoading.value) return

  await loadRegressionRuns()
  if (!disposed) await loadReports()
}

const indexUrl = '/assistant/admin/retrieval-index'
const indexStatus = ref(null)
const indexBusy = ref(false)
const indexError = ref('')
const indexStateLabels = {
  idle: '本次服务启动后尚未重建',
  running: '正在重建索引…',
  completed: '索引重建完成',
  failed: '索引重建失败'
}
let indexPollTimer

async function loadIndexStatus() {
  if (disposed || indexBusy.value) return
  clearTimeout(indexPollTimer)
  indexBusy.value = true
  indexError.value = ''
  try {
    const { data } = await request.get(indexUrl, { timeout: 12000 })
    if (disposed) return
    if (data?.code !== 200 || !data.data?.index || !data.data?.rebuild) {
      throw new Error(data?.message || '读取索引状态失败')
    }
    indexStatus.value = data.data
    if (data.data.rebuild.state === 'running') {
      indexPollTimer = setTimeout(loadIndexStatus, 2000)
    }
  } catch (cause) {
    if (!disposed) {
      indexStatus.value = null
      indexError.value = cause.response?.data?.message || cause.message || '读取索引状态失败'
    }
  } finally {
    indexBusy.value = false
  }
}

async function startIndexRebuild() {
  if (disposed || indexBusy.value || indexStatus.value?.rebuild.state === 'running') return
  indexBusy.value = true
  indexError.value = ''
  try {
    const { data } = await request.post(indexUrl + '/rebuild', undefined, { timeout: 12000 })
    if (data?.code !== 200) throw new Error(data?.message || '提交重建失败')
  } catch (cause) {
    if (cause.response?.status !== 409) {
      if (!disposed) {
        indexError.value = cause.response?.data?.message || cause.message || '提交重建失败'
      }
      return
    }
  } finally {
    indexBusy.value = false
  }
  await loadIndexStatus()
}

onMounted(() => {
  void refreshHistory()
  void loadIndexStatus()
})
onBeforeUnmount(() => {
  // 离开页面后停止发出新的状态查询。
  disposed = true
  clearTimeout(pollTimer)
  clearTimeout(indexPollTimer)
})
</script>

<style scoped>
.history-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

.history-header h2 {
  margin: 0;
}

.regression-history {
  margin-top: 24px;
}

.run-alert-line {
  display: block;
}
.run-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 12px;
}
</style>