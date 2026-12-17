<template>
  <section aria-labelledby="snapshot-title">
    <div class="snapshot-toolbar">
      <h2 id="snapshot-title">会话快照</h2>
      <el-button :disabled="!!pending" :loading="pending === 'load'" @click="refresh">
        刷新
      </el-button>
    </div>

    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />

    <div class="snapshot-toolbar">
      <el-select
        v-model="conversationId"
        aria-label="源会话"
        placeholder="选择已有会话"
        filterable
        :disabled="!!pending"
      >
        <el-option
          v-for="item in conversations"
          :key="item.id"
          :label="'#' + item.id + ' ' + item.title"
          :value="item.id"
        />
      </el-select>

      <el-button
        type="primary"
        :disabled="conversationId === null || !!pending"
        :loading="pending === 'create'"
        @click="createSnapshot"
      >
        创建快照
      </el-button>
    </div>
    <div class="snapshot-toolbar">
      <el-select
        v-model="promptVersion"
        aria-label="重放提示词版本"
        :disabled="!!pending"
      >
        <el-option label="使用当前已发布版本" :value="0" />
        <el-option
          v-for="item in promptVersions"
          :key="item.version"
          :label="'v' + item.version + ' · ' + (promptStatusLabels[item.status] ?? item.status)"
          :value="item.version"
        />
      </el-select>
    </div>
    <el-table :data="snapshots" row-key="id" empty-text="暂无会话快照">
      <el-table-column prop="id" label="快照编号" width="100" />
      <el-table-column prop="title" label="会话标题" min-width="160" />
      <el-table-column prop="messageCount" label="消息数" width="90" />
            <el-table-column label="操作" width="360">
        <template #default="{ row }">
          <el-button link type="primary" :disabled="!!pending" @click="downloadSnapshot(row.id)">
            导出 JSON
          </el-button>
                    <el-button
            link
            type="primary"
            :disabled="!!pending"
            :loading="pending === 'replay-' + row.id"
            @click="replaySnapshot(row.id)"
          >
            重放
          </el-button>
                    <el-button
            link
            type="primary"
            :disabled="!!pending"
            :loading="pending === 'history-' + row.id"
            @click="showReplayHistory(row.id)"
          >
            重放历史
          </el-button>
                    <el-button link type="primary" :disabled="!!pending" @click="openExperiments(row.id)">
            重放实验
          </el-button>
        </template>
      </el-table-column>
    </el-table>
        <el-dialog
      :model-value="replayResult !== null"
      title="会话重放结果"
      width="min(860px, 92vw)"
      @update:model-value="replayResult = $event ? replayResult : null"
    >
      <template v-if="replayResult">
        <p>追踪 ID {{ replayResult.replay.traceId }}</p>
        <p>实际提示词版本 {{ replayResult.replay.promptVersion ?? '未记录' }}</p>
        <h3>本轮问题</h3>
        <p class="replay-text">{{ replayResult.question }}</p>
        <h3>原回答</h3>
        <p class="replay-text">{{ replayResult.originalAnswer }}</p>
        <h3>重放回答</h3>
        <p class="replay-text">{{ replayResult.replay.answer }}</p>
      </template>
    </el-dialog>
        <el-dialog
      :model-value="replayHistory !== null"
      title="重放历史"
      width="min(920px, 92vw)"
      @update:model-value="replayHistory = $event ? replayHistory : null"
    >
          <template v-if="replayHistory && replayHistory.length >= 2">
        <div class="snapshot-toolbar" aria-label="选择对比记录">
          <el-select v-model="leftReplayId" aria-label="左侧重放记录">
            <el-option
              v-for="row in replayHistory"
              :key="row.id"
              :label="'#' + row.id + ' · ' + (row.promptVersion ?? '未记录')"
              :value="row.id"
              :disabled="row.id === rightReplayId"
            />
          </el-select>

          <el-select v-model="rightReplayId" aria-label="右侧重放记录">
            <el-option
              v-for="row in replayHistory"
              :key="row.id"
              :label="'#' + row.id + ' · ' + (row.promptVersion ?? '未记录')"
              :value="row.id"
              :disabled="row.id === leftReplayId"
            />
          </el-select>
        </div>

        <div class="replay-comparison">
          <el-card v-for="row in comparedReplays" :key="row.id" shadow="never">
            <template #header>
              #{{ row.id }} · {{ row.promptVersion ?? '未记录' }}
            </template>
            <div class="replay-text">{{ row.replayAnswer }}</div>
          </el-card>
        </div>
      </template>
      <el-table
        v-if="replayHistory !== null"
        :data="replayHistory"
        row-key="id"
        empty-text="此快照暂无重放记录"
      >
        <el-table-column type="expand">
          <template #default="{ row }">
            <p class="replay-text">{{ row.replayAnswer }}</p>
          </template>
        </el-table-column>
        <el-table-column prop="id" label="编号" width="76" />
        <el-table-column label="实际提示词版本" min-width="160">
          <template #default="{ row }">
            {{ row.promptVersion ?? '未记录' }}
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="重放时间" min-width="185" />
        <el-table-column label="追踪 ID" min-width="235">
          <template #default="{ row }">
            <span class="replay-text">{{ row.traceId }}</span>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>
        <el-dialog :model-value="experimentSnapshotId !== null" title="会话重放实验"
               width="min(1000px, 95vw)" @close="experimentSnapshotId = null">
      <el-alert v-if="error" :title="error" type="error" :closable="false" />
      <el-form label-position="top" :disabled="!!pending" @submit.prevent="startExperiment">
        <el-form-item label="实验名称">
          <el-input v-model="experimentName" maxlength="100" placeholder="可留空" />
        </el-form-item>
        <el-form-item label="模型">
          <el-select v-model="experimentModelIds" multiple>
            <el-option v-for="item in experimentModels" :key="item.id"
                       :label="item.displayName || item.id" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="Prompt 版本">
          <el-select v-model="experimentPrompts" multiple>
            <el-option v-for="item in promptVersions" :key="item.version"
                       :label="'v' + item.version" :value="item.version" />
          </el-select>
        </el-form-item>
        <el-form-item label="执行策略">
          <el-select v-model="experimentStrategies" multiple>
            <el-option label="自动" value="auto" />
            <el-option label="Direct" value="direct" />
            <el-option label="ReAct" value="react" />
          </el-select>
        </el-form-item>
        <el-button native-type="submit" type="primary" :disabled="!!pending || combinationCount < 2 || combinationCount > 12">
          开始实验（{{ combinationCount }} 组）
        </el-button>
        <el-button :disabled="!!pending" @click="refreshExperiments">刷新记录</el-button>
      </el-form>

      <el-table :data="experiments" row-key="id" empty-text="暂无重放实验">
        <el-table-column prop="name" label="实验" min-width="180" />
        <el-table-column label="进度">
          <template #default="{ row }">{{ row.finishedRuns }} / {{ row.totalRuns }}</template>
        </el-table-column>
        <el-table-column label="状态">
          <template #default="{ row }">{{ experimentStatus[row.status] ?? row.status }}</template>
        </el-table-column>
        <el-table-column label="操作">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="!!pending" @click="showExperiment(row.id)">
              查看结果
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <template v-if="experimentDetail">
        <h3>{{ experimentDetail.name }}</h3>
        <el-button :disabled="!!pending" @click="exportExperiment">导出 JSON</el-button>
        <el-table :data="experimentDetail.runs" empty-text="等待首组结果">
          <el-table-column type="expand">
            <template #default="{ row }">
              <div v-if="row.result">
                <p class="replay-text">{{ row.result.question }}</p>
                <p class="replay-text">{{ row.result.replay.answer }}</p>
                <p>追踪 ID {{ row.result.replay.traceId }}</p>
                <p>输入 {{ row.result.replay.inputTokens }} / 输出 {{ row.result.replay.outputTokens }} Token</p>
                <p>估算费用 {{ row.result.replay.estimatedCost ?? '未配置单价' }}</p>
              </div>
              <p v-else>{{ row.error }}</p>
            </template>
          </el-table-column>
          <el-table-column prop="requestedModelId" label="请求模型" min-width="160" />
          <el-table-column label="Prompt / 策略">
            <template #default="{ row }">v{{ row.requestedPromptVersion }} / {{ row.requestedStrategy }}</template>
          </el-table-column>
          <el-table-column label="实际执行" min-width="210">
            <template #default="{ row }">
              <template v-if="row.result">
                {{ row.result.replay.model }} · {{ row.result.replay.promptVersion }} · {{ row.result.replay.strategy }}
              </template>
              <span v-else>失败</span>
            </template>
          </el-table-column>
          <el-table-column prop="latencyMs" label="耗时（ms）" />
        </el-table>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '../../utils/request.js'

const endpoint = '/assistant/admin/conversation-snapshots'
const conversations = ref([])
const snapshots = ref([])
const conversationId = ref(null)
const pending = ref('')
const error = ref('')
const replayResult = ref(null)
const replayHistory = ref(null)
const leftReplayId = ref(null)
const rightReplayId = ref(null)
const comparedReplays = computed(() => {
  const rows = replayHistory.value ?? []
  return [leftReplayId.value, rightReplayId.value]
    .map(id => rows.find(row => row.id === id))
    .filter(Boolean)
})
const promptVersion = ref(0)
const promptVersions = ref([])
const promptStatusLabels = {
  published: '已发布',
  draft: '草稿',
  inactive: '已停用'
}
async function runAction(action, work) {
  if (pending.value) return
  pending.value = action
  error.value = ''
  try {
    await work()
  } catch (cause) {
    error.value = cause.response?.data?.message || cause.message || '会话快照操作失败'
  } finally {
    pending.value = ''
  }
}

async function loadSnapshots() {
  const { data: result } = await request.get(endpoint)
  if (
    result?.code !== 200 ||
    !Array.isArray(result.data?.conversations) ||
    !Array.isArray(result.data?.snapshots)
  ) {
    throw new Error(result?.message || '无法读取会话快照')
  }

  conversations.value = result.data.conversations
  snapshots.value = result.data.snapshots
  if (!conversations.value.some(row => row.id === conversationId.value)) {
    conversationId.value = null
  }
}

async function loadPromptVersions() {
  const { data: result } = await request.get('/assistant/admin/prompts')
  if (result?.code !== 200 || !Array.isArray(result.data)) {
    throw new Error(result?.message || '无法读取提示词版本')
  }

  promptVersions.value = result.data
  if (!promptVersions.value.some(item => item.version === promptVersion.value)) {
    promptVersion.value = 0
  }
}

function refresh() {
  return runAction('load', async () => {
    await loadSnapshots()
    await loadPromptVersions()
  })
}

function createSnapshot() {
  if (conversationId.value === null) return
  return runAction('create', async () => {
    const { data: result } = await request.post(endpoint, {
      conversationId: conversationId.value
    })
    if (result?.code !== 200) {
      throw new Error(result?.message || '无法创建会话快照')
    }

    ElMessage.success('会话快照已创建')
    await loadSnapshots()
  })
}

function downloadSnapshot(id) {
  return runAction('export', async () => {
    const { data: result } = await request.get(endpoint + '/' + id + '/export')
    if (result?.code !== 200 || typeof result.data !== 'string') {
      throw new Error(result?.message || '无法导出会话快照')
    }

    const file = new Blob([result.data], { type: 'application/json;charset=utf-8' })
    const url = URL.createObjectURL(file)
    const link = document.createElement('a')
    link.href = url
    link.download = 'conversation-snapshot-' + id + '.json'
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  })
}

function replaySnapshot(id) {
  return runAction('replay-' + id, async () => {
    const { data: result } = await request.post(
      endpoint + '/' + id + '/replay',
      undefined,
            {
        timeout: 75000,
        params: promptVersion.value === 0 ? {} : { promptVersion: promptVersion.value }
      }
    )
    if (result?.code !== 200 || !result.data?.replay?.traceId) {
      throw new Error(result?.message || '无法重放会话快照')
    }
    replayResult.value = result.data
  })
}
function showReplayHistory(id) {
  return runAction('history-' + id, async () => {
    const { data: result } = await request.get(endpoint + '/' + id + '/replays')
    if (result?.code !== 200 || !Array.isArray(result.data)) {
      throw new Error(result?.message || '无法读取重放历史')
    }
        leftReplayId.value = result.data[1]?.id ?? null
    rightReplayId.value = result.data[0]?.id ?? null
    replayHistory.value = result.data
  })
}
const experimentSnapshotId = ref(null)
const experimentName = ref('')
const experimentModels = ref([])
const experimentModelIds = ref([])
const experimentPrompts = ref([])
const experimentStrategies = ref(['auto'])
const experiments = ref([])
const experimentDetail = ref(null)
const experimentStatus = {
  running: '运行中', completed: '已完成', partial: '部分失败',
  failed: '失败', interrupted: '已中断'
}
const combinationCount = computed(() =>
  experimentModelIds.value.length * experimentPrompts.value.length * experimentStrategies.value.length
)
const experimentPath = id => endpoint + '/' + id + '/experiments'

function unwrapExperiment(result) {
  if (result?.code !== 200) throw new Error(result?.message || '重放实验操作失败')
  return result.data
}

async function loadExperiments(snapshotId) {
  const { data } = await request.get(experimentPath(snapshotId))
  if (experimentSnapshotId.value === snapshotId) experiments.value = unwrapExperiment(data)
}

async function readExperiment(snapshotId, id) {
  const { data } = await request.get(experimentPath(snapshotId) + '/' + id)
  if (experimentSnapshotId.value === snapshotId) experimentDetail.value = unwrapExperiment(data)
}

function openExperiments(snapshotId) {
  return runAction('experiments', async () => {
    experimentSnapshotId.value = snapshotId
    experimentName.value = ''
    experimentModels.value = []
    experimentModelIds.value = []
    experimentPrompts.value = []
    experimentStrategies.value = ['auto']
    experiments.value = []
    experimentDetail.value = null
    const { data } = await request.get('/assistant/admin/models')
    if (experimentSnapshotId.value !== snapshotId) return
    experimentModels.value = unwrapExperiment(data)
    await loadExperiments(snapshotId)
  })
}

function startExperiment() {
  const snapshotId = experimentSnapshotId.value
  return runAction('start-experiment', async () => {
    const { data } = await request.post(experimentPath(snapshotId), {
      name: experimentName.value,
      modelIds: experimentModelIds.value,
      promptVersions: experimentPrompts.value,
      strategies: experimentStrategies.value
    })
    const id = unwrapExperiment(data)
    await loadExperiments(snapshotId)
    await readExperiment(snapshotId, id)
  })
}

function refreshExperiments() {
  const snapshotId = experimentSnapshotId.value
  const id = experimentDetail.value?.id
  return runAction('refresh-experiments', async () => {
    await loadExperiments(snapshotId)
    if (id != null) await readExperiment(snapshotId, id)
  })
}

function showExperiment(id) {
  return runAction('experiment-detail', () => readExperiment(experimentSnapshotId.value, id))
}

function exportExperiment() {
  const detail = experimentDetail.value
  if (!detail) return
  const file = new Blob([JSON.stringify(detail, null, 2)], { type: 'application/json;charset=utf-8' })
  const url = URL.createObjectURL(file)
  const link = document.createElement('a')
  link.href = url
  link.download = 'conversation-replay-experiment-' + detail.id + '.json'
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

onMounted(refresh)
</script>

<style scoped>
.snapshot-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-block: 12px;
}

.snapshot-toolbar h2 {
  margin: 0 auto 0 0;
}

.snapshot-toolbar .el-select {
  width: min(360px, 100%);
}
.replay-text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}


.replay-comparison {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 320px), 1fr));
  gap: 12px;
  margin-bottom: 16px;
}
</style>