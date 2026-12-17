<template>
  <main class="music-page">
    <section class="music-intro">
      <div class="music-intro-icon">♫</div>
      <div>
        <p>AI MUSIC ASSISTANT</p>
        <h1>歌库智能助手</h1>
        <span>搜索歌曲、查询歌库，并获取个性化音乐推荐。</span>
      </div>
    </section>

    <section class="music-layout">
      <aside class="conversation-panel">
        <button class="new-conversation" type="button" @click="createConversation">
          <el-icon><Plus /></el-icon>
          新建对话
        </button>
<el-button :disabled="!tokenStore.token" @click="openTaskList">
  任务列表
</el-button>
        <div class="conversation-list">
          <button
            v-for="conversation in conversations"
            :key="conversation.id"
            type="button"
            class="conversation-item"
            :class="{ active: conversation.id === activeConversationId }"
            @click="selectConversation(conversation)"
          >
            <span>{{ conversation.title }}</span>

            <el-icon
              class="delete-conversation"
              title="删除对话"
              @click.stop="deleteConversation(conversation.id)"
            >
              <Delete />
            </el-icon>
          </button>
        </div>
      </aside>

      <section class="chat-panel">

        <div ref="messagesRef" class="chat-messages">
          <article
            v-for="(message, index) in messages"
            :key="index"
            class="chat-row"
            :class="message.role"
          >
            <div class="message-avatar">
              {{ message.role === 'assistant' ? '✦' : '你' }}
            </div>

            <div class="message-content">
          <div
  class="chat-bubble"
  v-html="renderMessage(message.content)"
></div>
              <el-button
                v-if="message.role === 'assistant' && message.id && message.traceId"
                type="primary"
                link
                @click="openMessageAudit(message)"
              >
                查看执行详情
              </el-button>
                          <div
                v-if="message.role === 'assistant' && message.id && message.traceId"
                role="group"
                aria-label="评价这条回复"
              >
                <el-button
                  v-for="option in feedbackOptions"
                  :key="option.value"
                  size="small"
                  :type="message.feedbackRating === option.value ? 'primary' : 'default'"
                  :aria-pressed="message.feedbackRating === option.value"
                  :disabled="feedbackPendingIds.has(message.id)"
                  @click="selectFeedback(message, option.value)"
                >
                  {{ option.label }}
                </el-button>
                <el-button
                  v-if="message.feedbackRating"
                  size="small"
                  link
                  :disabled="feedbackPendingIds.has(message.id)"
                  @click="updateMessageFeedback(message, null)"
                >
                  撤回评价
                </el-button>
              </div>
<!-- Agent 返回待确认计划时，显示操作说明和确认入口。 -->
<div
  v-if="message.role === 'assistant' && message.taskPlan"
  class="task-plan"
  :class="{ 'task-plan--located': locatedTaskId === message.taskPlan.id }"
>

  <p>{{ message.taskPlan.title }}</p>

  <p v-if="isTaskExpired(message.taskPlan)">
  任务已过期，请重新发起
</p>
<template v-else-if="message.taskPlan.status === 'pending'">
  <button
    type="button"
    :disabled="message.taskPlan.confirming"
    @click="confirmPlaylistTask(message)"
  >
    {{ message.taskPlan.confirming
      ? '提交中…'
      : ({
          add_to_playlist: '确认加入歌单',
          remove_from_playlist: '确认从歌单移除',
          rename_playlist: '确认重命名歌单',
          delete_playlist: '确认删除歌单',
          favorite_songs: '确认收藏',
          unfavorite_songs: '确认取消收藏'
        }[message.taskPlan.actionType] || '确认创建歌单') }}
  </button>

  <button
    type="button"
    :disabled="message.taskPlan.confirming"
    @click="cancelMusicTask(message)"
  >
    取消任务
  </button>
</template>

<p v-else-if="message.taskPlan.status === 'cancelled'">
  {{ message.taskPlan.resultMessage || '已取消任务' }}
</p>
<template v-else-if="message.taskPlan.status === 'failed'">
  <p>{{ message.taskPlan.errorMessage || '任务执行失败' }}</p>
  <button
    v-if="message.taskPlan.retryable"
    type="button"
    :disabled="message.taskPlan.confirming"
    @click="retryMusicTask(message)"
  >
    重新确认
  </button>
</template>
  <p v-else-if="message.taskPlan.status === 'succeeded'">
    {{ message.taskPlan.resultMessage || '歌单创建成功' }}
  </p>

  <p v-else>
    当前任务状态：{{ message.taskPlan.status }}
  </p>
</div>
<!-- 展示 Agent 返回的歌曲资料，并为每首歌提供原生音频控制器。 -->
<div
  v-if="message.role === 'assistant' && (message.songRefs || []).length"
  class="song-reference-list"
>
  <div
    v-for="song in message.songRefs"
    :key="song.audioId"
    class="song-reference"
  >
    <!-- 保留歌曲详情查询，播放器操作不会触发详情请求。 -->
    <button
      type="button"
      class="song-reference-detail"
      :disabled="songDetailLoading"
      @click="loadSongDetail(song.audioId)"
    >
      <strong>{{ song.songName }}</strong>
      <span>{{ song.singer }} · {{ song.genre }}</span>
      <span class="song-reference-action">查看详情</span>
    </button>

    <!-- 浏览器通过 8082 音频流接口播放；不把本地文件路径暴露给页面。 -->
  <audio
  class="song-reference-player"
  controls
  preload="none"
  :src="getSongAudioUrl(song.audioId)"
  :aria-label="`播放 ${song.songName}`"
  @play="recordPlaybackStart(song.audioId, $event)"
  @ended="clearPlaybackSession($event)"
></audio>
  </div>
</div>
            </div>
          </article>
        </div>

        <div class="quick-questions">
          <button
            v-for="question in quickQuestions"
            :key="question"
            type="button"
            @click="askQuestion(question)"
          >
            {{ question }}
          </button>
        </div>
        <section v-if="tokenStore.token" class="preference-panel">
          <div class="preference-header">
            <strong>今日 AI 用量</strong>
            <button
              type="button"
              class="preference-refresh"
              aria-label="刷新今日 AI 用量"
              :disabled="dailyQuotaLoading"
              @click="loadDailyQuota"
            >
              <el-icon><Refresh /></el-icon>
            </button>
          </div>

          <div role="status">
            <p v-if="dailyQuotaLoading" class="preference-empty">正在读取今日用量…</p>
            <p v-else-if="dailyQuotaError" class="preference-empty">{{ dailyQuotaError }}</p>
            <template v-else-if="dailyQuota">
              <p class="preference-empty">
                {{ dailyQuota.date }} · {{ dailyQuota.requestCount }} 次请求 ·
                输入 {{ dailyQuota.inputTokens }} / 输出 {{ dailyQuota.outputTokens }} Token
              </p>
              <p v-if="dailyQuota.enabled" class="preference-empty">
                已用 {{ dailyQuota.usedCost }} · 每日上限 {{ dailyQuota.dailyLimit }} ·
                剩余 {{ dailyQuota.remainingCost }}
                <strong v-if="dailyQuota.limitReached">（今日额度已用完）</strong>
              </p>
              <p v-else class="preference-empty">每日费用上限未启用</p>
            </template>
          </div>
        </section>
<section class="preference-panel">
  <div class="preference-header">
    <strong>我的音乐偏好</strong>

    <button
      type="button"
      class="preference-refresh"
      title="刷新偏好"
      aria-label="刷新偏好"
      :disabled="preferencesLoading"
      @click="loadPreferences"
    >
      <el-icon><Refresh /></el-icon>
    </button>
  </div>
  <div class="preference-header">
    <span>记住音乐偏好</span>
    <el-switch
      aria-label="记住音乐偏好"
      :model-value="memoryEnabled === true"
      :loading="memoryAction === 'settings'"
      :disabled="memoryEnabled === null || preferencesLoading || memoryAction !== null"
      @change="setMemoryEnabled"
    />
  </div>
  <el-button
    size="small"
    type="danger"
    plain
    :loading="memoryAction === 'clear'"
    :disabled="preferencesLoading || memoryAction !== null || preferences.length === 0 ||
      updatingPreferenceId !== null || deletingPreferenceId !== null"
    @click="clearPreferences"
  >
    清空偏好
  </el-button>

  <p v-if="preferencesLoading" class="preference-empty">
    正在加载偏好…
  </p>

  <p
    v-else-if="preferences.length === 0"
    class="preference-empty"
  >
    暂无已保存的音乐偏好
  </p>

  <ul v-else class="preference-list">
    <li
      v-for="preference in preferences"
      :key="preference.id"
      class="preference-item"
    >
      <span class="preference-type">
        {{ preference.memoryType === 'preference' ? '喜欢' : '回避' }}
      </span>
            <span class="preference-content">
        {{ preference.content }}
               <template v-if="preference.status === 'expired' || preference.status === 'superseded'">
          <small>{{ preference.status === 'superseded' ? '（已被替代）' : '（已过期）' }}</small>
          <el-button
            link
            type="primary"
            size="small"
            :disabled="memoryAction !== null || updatingPreferenceId !== null ||
              deletingPreferenceId !== null"
            @click="reactivatePreference(preference.id)"
          >
            重新启用
          </el-button>
        </template>
               <small v-else-if="preference.expiresAt">
          （有效期至 {{ new Date(preference.expiresAt).toLocaleString('zh-CN', { hour12: false }) }}）
        </small>
        <small v-if="preference.status === 'active' && preference.accessCount > 0">
          （已召回 {{ preference.accessCount }} 次）
        </small>
      </span>

            <button
        type="button"
        class="preference-edit"
        title="修改这条偏好"
        :aria-label="`修改偏好：${preference.content}`"
              :disabled="
          memoryAction !== null ||
          deletingPreferenceId === preference.id ||
          updatingPreferenceId === preference.id
        "
        @click="editPreference(preference)"
      >
        <el-icon><Edit /></el-icon>
      </button>
      <button
        type="button"
        class="preference-delete"
        title="删除这条偏好"
        :aria-label="`删除偏好：${preference.content}`"
                :disabled="memoryAction !== null || deletingPreferenceId === preference.id"
        @click="deletePreference(preference.id)"
      >
        <el-icon><Delete /></el-icon>
      </button>
    </li>
  </ul>
</section>
        <section class="song-detail-panel">
  <div class="song-detail-header">
    <strong>歌曲详情查询</strong>
    <span>输入歌曲 ID 查看歌库信息</span>
  </div>

  <div class="song-detail-form">
    <input
      v-model="songIdInput"
      type="number"
      min="1"
      placeholder="例如：1"
      @keydown.enter.prevent="loadSongDetail"
    />

    <button
      type="button"
      :disabled="songDetailLoading"
      @click="loadSongDetail"
    >
      {{ songDetailLoading ? '查询中…' : '查询详情' }}
    </button>
  </div>

  <div v-if="songDetail" class="song-detail-result">
    <p><strong>歌名：</strong>{{ songDetail.songName }}</p>
    <p><strong>歌手：</strong>{{ songDetail.singer }}</p>
    <p><strong>类型：</strong>{{ songDetail.genre }}</p>
    <p><strong>来源：</strong>{{ songDetail.source }}</p>
    <p><strong>简介：</strong>{{ songDetail.introduction }}</p>
  </div>
</section>

        <form class="chat-input-row" @submit.prevent="sendMessage">
          <textarea
            v-model="draft"
            rows="1"
            placeholder="问问歌库，例如：推荐适合学习时听的歌曲"
            @keydown.enter.exact.prevent="sendMessage"
          />
<div class="chat-input-actions">
  <div v-if="tokenStore.token" class="conversation-model">   
  <label for="conversation-model">当前会话模型</label>
  <el-select
    id="conversation-model"
    size="small"
    :model-value="activeConversation?.selectedModelId ?? ''"
    :empty-values="[null, undefined]"
    :loading="modelOptionsLoading || Boolean(activeConversation?.savingModel)"
    :disabled="!activeConversation || sending || modelOptionsLoading || activeConversation?.savingModel"
    @change="saveConversationModel"
  >
    <el-option label="系统默认" value="" />
    <el-option
      v-if="activeConversation?.selectedModelId &&
        !modelOptions.some(model => model.id === activeConversation.selectedModelId)"
      :label="activeConversation.selectedModelId"
      :value="activeConversation.selectedModelId"
      disabled
    />
    <el-option
      v-for="model in modelOptions"
      :key="model.id"
      :label="model.displayName || model.model"
      :value="model.id"
    />
  </el-select>
  <span v-if="modelOptionsError" role="status">{{ modelOptionsError }}</span>
</div><el-button
  v-if="sending"
  native-type="button"
  :disabled="!activeStreamTraceId || stoppingGeneration"
  @click="stopAssistantGeneration"
>
  {{ stoppingGeneration ? '正在停止…' : '停止生成' }}
</el-button>
          <!-- 回复期间禁用按钮，函数内部同时拦截回车发送。 -->
          <button
            type="submit"
            class="send-button"
            :disabled="sending || activeConversation?.savingModel || !draft.trim() || !activeConversationId"
          >
            <el-icon><Promotion /></el-icon>
            {{ sending ? '回复中…' : '发送' }}
          </button>
        </div>
        </form>
      </section>
    </section>
    <el-dialog
  v-model="taskListVisible"
  title="最近任务（最多 50 条）"
  width="min(760px, 92vw)"
  @closed="finishTaskJump"
>
  <div v-if="taskList" v-loading="taskList.loading">
    <label for="task-list-status">任务状态</label>
<el-select
  id="task-list-status"
  v-model="taskListStatus"
  size="small"
  style="width: 120px; margin: 0 8px"
  @change="openTaskList"
  :disabled="taskList.actingTaskId !== null"
>
  <el-option label="全部状态" value="" />
  <el-option
    v-for="(label, status) in taskStatusLabels"
    :key="status"
    :label="label"
    :value="status"
  />
</el-select>
    <el-button size="small"  :disabled="taskList.loading || taskList.actingTaskId !== null" @click="openTaskList">刷新</el-button>
    <el-alert v-if="taskList.error" :title="taskList.error" type="error" :closable="false" />
    <el-table v-else :data="taskList.items" empty-text="暂无任务">
      <el-table-column prop="title" label="任务" min-width="160" />
      <el-table-column label="状态" width="85">
        <template #default="{ row }">
          {{ taskStatusLabels[row.status] || row.status }}
        </template>
      </el-table-column>
      <el-table-column label="结果" min-width="120">
  <template #default="{ row }">
    {{ row.status === 'expired' ? '超过确认时限，请重新发起' : row.message }}
  </template>
</el-table-column>
      <el-table-column prop="updatedAt" label="更新时间" width="168" />
      <el-table-column label="会话" min-width="105">
        <template #default="{ row }">
          <el-button link type="primary" :disabled="sending" @click="openTaskConversation(row)">
            {{ row.conversationTitle || '打开会话' }}
          </el-button>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="96">
  <template #default="{ row }">
    <el-button
      v-if="row.status === 'pending'"
      link
      type="danger"
      :loading="taskList.actingTaskId === row.id"
      :disabled="taskList.actingTaskId !== null"
      @click="cancelTaskFromList(row)"
    >
      取消任务
    </el-button>
        <el-button
      v-else-if="row.status === 'failed' && row.retryable === 1"
      link
      type="primary"
      :loading="taskList.actingTaskId === row.id"
      :disabled="taskList.loading || taskList.actingTaskId !== null"
      @click="retryTaskFromList(row)"
    >
      重新确认
    </el-button>
  </template>
</el-table-column>
    </el-table>
  </div>
</el-dialog>
        <el-dialog v-model="auditVisible" title="执行详情" width="min(560px, 92vw)">
      <p v-if="auditPanel?.loading" role="status">正在读取执行详情…</p>
      <el-alert
        v-else-if="auditPanel?.error"
        :title="auditPanel.error"
        type="error"
        :closable="false"
      />
      <el-descriptions v-else-if="auditPanel?.record" :column="1" border>
        <el-descriptions-item label="追踪 ID">
          <code style="overflow-wrap: anywhere">{{ auditPanel.record.traceId }}</code>
        </el-descriptions-item>
        <el-descriptions-item label="模型">
          {{ auditPanel.record.model }}
        </el-descriptions-item>
                <el-descriptions-item label="提示词版本">
          {{
            auditPanel.record.promptVersion && auditPanel.record.promptVersion !== 'none'
              ? auditPanel.record.promptVersion
              : '未记录'
          }}
        </el-descriptions-item>
        <el-descriptions-item label="执行策略">
          {{ auditPanel.record.selectedStrategy }}
        </el-descriptions-item>
        <el-descriptions-item label="模型调用">
          {{ auditPanel.record.modelCalls }} 次
        </el-descriptions-item>
        <el-descriptions-item label="Token 用量">
          输入 {{ auditPanel.record.inputTokens }}，输出 {{ auditPanel.record.outputTokens }}，
          合计 {{ auditPanel.record.totalTokens }}
        </el-descriptions-item>
        <el-descriptions-item label="总耗时">
          {{ auditPanel.record.latencyMs }} 毫秒
        </el-descriptions-item>
                <el-descriptions-item label="Agent 阶段">
          <ul v-if="auditPanel.record.agentSteps?.length">
            <li
              v-for="(step, index) in auditPanel.record.agentSteps"
              :key="index"
            >
              {{ step.agent }} · {{ step.status }}
              <span v-if="step.durationMs">· {{ step.durationMs }} 毫秒</span>
              <span v-if="step.summary">· {{ step.summary }}</span>
            </li>
          </ul>
          <span v-else>本次请求没有 Agent 阶段记录</span>
        </el-descriptions-item>
        <el-descriptions-item label="工具执行">
          <ul v-if="auditPanel.record.toolExecutions?.length">
            <li v-for="(tool, index) in auditPanel.record.toolExecutions" :key="index">
              第 {{ tool.round }} 轮 · {{ tool.tool }} ·
              {{ tool.success ? '成功' : '失败' }} · {{ tool.durationMs }} 毫秒
              <span v-if="tool.errorCode">（{{ tool.errorCode }}）</span>
            </li>
          </ul>
          <span v-else>暂无工具执行明细</span>
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>
        <el-dialog
      v-if="feedbackForm"
      :model-value="true"
      title="这条回复哪里没帮助？"
      width="min(440px, 92vw)"
      :close-on-click-modal="false"
      :close-on-press-escape="!feedbackPendingIds.has(feedbackForm.message.id)"
      :show-close="!feedbackPendingIds.has(feedbackForm.message.id)"
      @close="feedbackForm = null"
    >
      <el-form label-position="top" :disabled="feedbackPendingIds.has(feedbackForm.message.id)">
        <el-form-item label="反馈原因（选填）">
          <el-select v-model="feedbackForm.reason" placeholder="请选择原因">
            <el-option
              v-for="option in feedbackReasons"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>

        <el-form-item v-if="feedbackForm.reason === 'other'" label="具体问题" required>
          <el-input
            v-model="feedbackForm.detail"
            type="textarea"
            :rows="3"
            :maxlength="300"
            show-word-limit
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button
          :disabled="feedbackPendingIds.has(feedbackForm.message.id)"
          @click="feedbackForm = null"
        >
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="feedbackPendingIds.has(feedbackForm.message.id)"
          :disabled="feedbackForm.reason === 'other' && !feedbackForm.detail.trim()"
          @click="submitFeedbackReason"
        >
          提交评价
        </el-button>
      </template>
    </el-dialog>
  </main>
</template>

<script setup>
import { Delete, Edit, Plus, Promotion, Refresh } from '@element-plus/icons-vue'
import {
  computed,
  nextTick,
  onMounted,
  reactive,
  ref,
  watch
} from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useTokenStore } from '../stores/token.js'
// 分别提供歌曲详情查询和受后端校验的音频流地址。
import {
  getSongAudioUrl,
  getSongDetail
} from '../api/musicCatalog.js'

// 监听 Pinia 中的登录令牌变化，识别账号切换。
const tokenStore = useTokenStore()

const draft = ref('')
// 歌曲详情查询区域使用的状态。
const songIdInput = ref('1')
const songDetail = ref(null)
const songDetailLoading = ref(false)
// 标记本页面是否正在等待 AI 回复，防止重复发送和操作会话。
const sending = ref(false)
// 记录哪些 audio 元素本轮播放已经提交，避免暂停后继续时重复计数。
const playbackRecordedElements = new WeakSet()
const messagesRef = ref(null)
const conversations = ref([])
const activeConversationId = ref(null)// 保存当前登录用户的偏好列表和加载状态。
const dailyQuota = ref(null)
const dailyQuotaLoading = ref(false)
const dailyQuotaError = ref('')
let dailyQuotaRequestId = 0
const preferences = ref([])
const preferencesLoading = ref(false)
const memoryEnabled = ref(null)
const memoryAction = ref(null)
let preferencesRequestId = 0
const deletingPreferenceId = ref(null)
// 保存当前正在提交修改的偏好 ID，避免重复提交。
const updatingPreferenceId = ref(null)
const activeConversation = computed(() =>
  conversations.value.find(
    item => item.id === activeConversationId.value
  )
)
const messages = computed(() => activeConversation.value?.messages ?? [])
const taskClock = ref(performance.now())

const taskDeadline = (remainingMs) =>
  remainingMs == null ? null : performance.now() + remainingMs

const nextTaskDeadline = computed(() => {
  let nextDeadline = Infinity
  for (const { taskPlan: plan } of messages.value) {
    if (plan?.status === 'pending' && plan.deadline > taskClock.value) {
      nextDeadline = Math.min(nextDeadline, plan.deadline)
    }
  }
  return nextDeadline
})

watch(nextTaskDeadline, (deadline, _, onCleanup) => {
  if (!Number.isFinite(deadline)) return

  const timer = window.setTimeout(() => {
    taskClock.value = performance.now()
  }, Math.ceil(Math.max(0, deadline - performance.now())))

  onCleanup(() => window.clearTimeout(timer))
}, { immediate: true })

const isTaskExpired = (plan) =>
  plan.status === 'expired' ||
  (plan.status === 'pending' && !plan.confirming &&
    plan.deadline != null && plan.deadline <= taskClock.value)

// 所有助手 API 请求都带上当前登录令牌；身份由后端验证和解析。
const assistantRequest = (url, options = {}) => {
  const token = localStorage.getItem('token')

  return fetch(url, {
    ...options,
    headers: {
      ...(options.headers || {}),
      ...(token ? { Authorization: token } : {})
    }
  })
}

// 统一检查 Spring Boot 的 HTTP 响应和 Result 业务状态。
const readAssistantResult = async (response) => {
  if (!response.ok) {
    throw new Error(`请求失败，HTTP ${response.status}`)
  }

  const result = await response.json()

  if (result.code !== 200) {
    throw new Error(result.message || '音乐助手请求失败')
  }

  return result.data
}
const modelOptions = ref([])
const modelOptionsLoading = ref(false)
const modelOptionsError = ref('')

watch(() => tokenStore.token, async (token, _, onCleanup) => {
  let current = true
  onCleanup(() => { current = false })

  modelOptions.value = []
  modelOptionsError.value = ''
  modelOptionsLoading.value = Boolean(token)
  if (!token) return

  try {
    const items = await readAssistantResult(await assistantRequest('/api/assistant/models'))
    if (current && tokenStore.token === token) modelOptions.value = items
  } catch (error) {
    if (current && tokenStore.token === token) {
      modelOptionsError.value = error.message || '加载可选模型失败'
    }
  } finally {
    if (current && tokenStore.token === token) modelOptionsLoading.value = false
  }
}, { immediate: true })

const saveConversationModel = async (modelId) => {
  const conversation = activeConversation.value
  const token = tokenStore.token
  if (!conversation || !token || sending.value || conversation.savingModel ||
      modelId === (conversation.selectedModelId ?? '')) {
    return
  }

  conversation.savingModel = true
  try {
    const result = await readAssistantResult(await assistantRequest(
      `/api/assistant/conversations/${conversation.id}/model`,
      {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ modelId })
      }
    ))

    if (tokenStore.token === token) {
      conversation.selectedModelId = result.selectedModelId
    }
  } catch (error) {
    if (tokenStore.token === token) {
      ElMessage.error(error.message || '保存会话模型失败')
    }
  } finally {
    conversation.savingModel = false
  }
}
let pendingTaskJump = null
const locatedTaskId = ref(null)
const taskListStatus = ref('')
const taskList = ref(null)
const taskListVisible = computed({
  get: () => taskList.value !== null,
  set: (visible) => {
    if (!visible) {
  taskList.value = null
  taskListStatus.value = ''
 
}
  }
})

const taskStatusLabels = {
  pending: '待确认',
  executing: '执行中',
  succeeded: '已完成',
  failed: '失败',
  cancelled: '已取消',
  expired: '已过期'
}

watch(() => tokenStore.token, () => {
  taskList.value = null
  taskListStatus.value = ''
  locatedTaskId.value = null
})

const openTaskList = async () => {
  const requestToken = tokenStore.token
  if (!requestToken) return

  const panel = reactive({ loading: true, error: '', items: [], actingTaskId: null })
  taskList.value = panel
  try {
    const status = taskListStatus.value
const url = status
  ? `/api/assistant/tasks?status=${encodeURIComponent(status)}`
  : '/api/assistant/tasks'
const items = await readAssistantResult(await assistantRequest(url))
    if (tokenStore.token === requestToken && taskList.value === panel) {
      panel.items = items
    }
  } catch (error) {
    if (tokenStore.token === requestToken && taskList.value === panel) {
      panel.error = error.message || '加载任务列表失败'
    }
  } finally {
    panel.loading = false
  }
}
const openTaskConversation = (task) => {
  if (sending.value) return

  const conversation = conversations.value.find(item => item.id === task.conversationId)
  if (!conversation) {
    ElMessage.info('当前会话列表中没有这条会话，请刷新页面后重试')
    return
  }

  pendingTaskJump = { conversation, taskId: task.id, token: tokenStore.token }
  taskListVisible.value = false
}

const finishTaskJump = async () => {
  const jump = pendingTaskJump
  pendingTaskJump = null
  if (!jump || tokenStore.token !== jump.token) return

  await selectConversation(jump.conversation, jump.taskId)
}
// 每次打开都创建独立的状态。即使旧请求晚返回，也只会写回原来的弹窗状态。
const auditPanel = ref(null)
const auditVisible = computed({
  get: () => auditPanel.value !== null,
  set: (visible) => {
    if (!visible) auditPanel.value = null
  }
})

// 切换账号或会话时关闭弹窗，避免继续显示上一条会话的详情。
watch([() => tokenStore.token, activeConversationId], () => {
  auditPanel.value = null
})

const openMessageAudit = async (message) => {
  if (!message.id || !message.traceId || !tokenStore.token) {
    return
  }

  const panel = reactive({ loading: true, error: '', record: null })
  auditPanel.value = panel

  try {
    // Java 从登录令牌识别当前用户，并校验该消息所属的会话。
    panel.record = await readAssistantResult(
      await assistantRequest(`/api/assistant/messages/${message.id}/audit`)
    )
  } catch (error) {
    panel.error = error.message || '读取执行详情失败'
  } finally {
    panel.loading = false
  }
}
const feedbackOptions = [
  { value: 'helpful', label: '有帮助' },
  { value: 'not_helpful', label: '没帮助' }
]
const feedbackReasons = [
  { value: '', label: '不填写原因' },
  { value: 'inaccurate', label: '内容不准确' },
  { value: 'misunderstood', label: '没有理解问题' },
  { value: 'bad_recommendation', label: '推荐不合适' },
  { value: 'too_long', label: '内容太长' },
  { value: 'other', label: '其他原因' }
]

const feedbackForm = ref(null)
const feedbackPendingIds = reactive(new Set())

// 切换账号或会话时关闭弹窗，避免提交上一条回复的草稿。
watch([() => tokenStore.token, activeConversationId], () => {
  feedbackForm.value = null
}, { flush: 'sync' })

function selectFeedback(message, rating) {
  if (rating === 'not_helpful') {
    // 再次打开时，回填上次保存的原因和说明。
    feedbackForm.value = {
      message,
      reason: message.feedbackReason ?? '',
      detail: message.feedbackDetail ?? ''
    }
    return
  }

  void updateMessageFeedback(message, rating)
}

async function submitFeedbackReason() {
  const form = feedbackForm.value
  if (!form) return

  const reason = form.reason || null
  const detail = reason === 'other' ? form.detail.trim() : null
  if (reason === 'other' && !detail) return

  const saved = await updateMessageFeedback(form.message, 'not_helpful', reason, detail)
  if (saved && feedbackForm.value === form) {
    feedbackForm.value = null
  }
}

const updateMessageFeedback = async (message, rating, reason = null, detail = null) => {
  const requestToken = tokenStore.token
  const conversation = activeConversation.value
  const messageId = message.id

  if (!requestToken || !conversation || !messageId || !message.traceId
      || feedbackPendingIds.has(messageId)) {
    return false
  }

  // 同为「没帮助」时，只要原因或说明变化，也要保存。
  if ((message.feedbackRating ?? null) === rating
      && (message.feedbackReason ?? null) === reason
      && (message.feedbackDetail ?? null) === detail) {
    return true
  }

  const removing = rating === null
  const options = removing
    ? { method: 'DELETE' }
    : {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ rating, reason, detail })
      }

  feedbackPendingIds.add(messageId)
  try {
    const result = await readAssistantResult(
      await assistantRequest(`/api/assistant/messages/${messageId}/feedback`, options)
    )

    // 账号切换后，忽略旧请求的返回结果。
    if (tokenStore.token !== requestToken) return false

    const savedMessage = conversation.messages.find(item => item.id === messageId)
    if (savedMessage) {
      savedMessage.feedbackRating = removing ? null : result.rating
      savedMessage.feedbackReason = reason
      savedMessage.feedbackDetail = detail
    }
    if (activeConversation.value === conversation) {
      ElMessage.success(removing ? '评价已撤回' : '评价已保存')
    }
    return true
  } catch (error) {
    if (tokenStore.token === requestToken && activeConversation.value === conversation) {
      ElMessage.error(error.message || (removing ? '撤回评价失败' : '保存评价失败'))
    }
    return false
  } finally {
    feedbackPendingIds.delete(messageId)
  }
}
const loadDailyQuota = async () => {
  const token = tokenStore.token
  const requestId = ++dailyQuotaRequestId
  const isCurrent = () => requestId === dailyQuotaRequestId && tokenStore.token === token

  dailyQuotaError.value = ''
  dailyQuotaLoading.value = Boolean(token)
  if (!token) return

  try {
    const response = await fetch('/api/assistant/usage/daily', {
      headers: { Authorization: token }
    })
    const usage = await readAssistantResult(response)
    if (isCurrent()) dailyQuota.value = usage
  } catch {
    if (isCurrent()) {
      dailyQuota.value = null
      dailyQuotaError.value = '暂时无法读取今日 AI 用量'
    }
  } finally {
    if (isCurrent()) dailyQuotaLoading.value = false
  }
}

watch(() => tokenStore.token, () => {
  dailyQuota.value = null
  void loadDailyQuota()
}, { immediate: true })
// 从 8080 读取当前登录用户自己的偏好。
const loadPreferences = async () => {
  const requestToken = tokenStore.token
  if (!requestToken || memoryAction.value !== null) return

  const requestId = ++preferencesRequestId
  const isCurrent = () =>
    tokenStore.token === requestToken && requestId === preferencesRequestId
  preferencesLoading.value = true

  try {
    const [list, settings] = await Promise.allSettled([
      assistantRequest('/api/assistant/preferences').then(readAssistantResult),
      assistantRequest('/api/assistant/preferences/settings').then(readAssistantResult)
    ])
    if (!isCurrent()) return

    if (list.status === 'fulfilled') {
      preferences.value = Array.isArray(list.value) ? list.value : []
    } else {
      ElMessage.error('加载音乐偏好失败')
    }

    if (settings.status === 'fulfilled' && typeof settings.value?.enabled === 'boolean') {
      memoryEnabled.value = settings.value.enabled
    } else {
      memoryEnabled.value = null
      ElMessage.error('加载音乐偏好开关失败')
    }
  } finally {
    if (isCurrent()) preferencesLoading.value = false
  }
}

const setMemoryEnabled = async (enabled) => {
  const requestToken = tokenStore.token
  if (!requestToken || memoryAction.value !== null || preferencesLoading.value) return

  const requestId = preferencesRequestId
  const isCurrent = () =>
    tokenStore.token === requestToken && requestId === preferencesRequestId
  memoryAction.value = 'settings'

  try {
    const data = await assistantRequest('/api/assistant/preferences/settings', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ enabled })
    }).then(readAssistantResult)
    if (isCurrent()) memoryEnabled.value = data.enabled
  } catch (error) {
    if (isCurrent()) ElMessage.error(error.message || '保存音乐偏好开关失败')
  } finally {
    if (isCurrent()) memoryAction.value = null
  }
}

const clearPreferences = async () => {
  const requestToken = tokenStore.token
  if (!requestToken || memoryAction.value !== null || preferencesLoading.value ||
      updatingPreferenceId.value !== null || deletingPreferenceId.value !== null) return

  const requestId = preferencesRequestId
  const isCurrent = () =>
    tokenStore.token === requestToken && requestId === preferencesRequestId
  memoryAction.value = 'clear'

  try {
    await ElMessageBox.confirm(
      '将删除当前账号保存的所有音乐偏好。确定清空吗？',
      '清空偏好',
      { type: 'warning', confirmButtonText: '确认清空', cancelButtonText: '取消' }
    )
    if (!isCurrent()) return

    await assistantRequest('/api/assistant/preferences', {
      method: 'DELETE'
    }).then(readAssistantResult)
    if (isCurrent()) {
      preferences.value = []
      ElMessage.success('音乐偏好已清空')
    }
  } catch (error) {
    if (isCurrent() && error !== 'cancel' && error !== 'close') {
      ElMessage.error(error.message || '清空音乐偏好失败')
    }
  } finally {
    if (isCurrent()) memoryAction.value = null
  }
}

const reactivatePreference = async (preferenceId) => {
  const requestToken = tokenStore.token
  if (!requestToken || memoryAction.value !== null || preferencesLoading.value ||
      updatingPreferenceId.value !== null || deletingPreferenceId.value !== null) return

  const requestId = preferencesRequestId
  const isCurrent = () =>
    tokenStore.token === requestToken && requestId === preferencesRequestId
  memoryAction.value = 'reactivate'

  try {
    const result = await assistantRequest(
      `/api/assistant/preferences/${preferenceId}/reactivate`,
      { method: 'POST' }
    ).then(readAssistantResult)
    if (!isCurrent()) return
    if (!result?.reactivated) throw new Error('偏好没有重新启用成功')

        ElMessage.success('音乐偏好已重新启用')
    memoryAction.value = null
    await loadPreferences()
  } catch (error) {
    if (isCurrent()) ElMessage.error(error.message || '重新启用音乐偏好失败')
  } finally {
    if (isCurrent()) memoryAction.value = null
  }
}

// 删除当前用户自己的偏好，成功后才从页面列表移除。
const deletePreference = async (preferenceId) => {
  if (deletingPreferenceId.value !== null) {
    return
  }

  const requestToken = tokenStore.token
  if (!requestToken) {
    ElMessage.warning('请先登录')
    return
  }

  deletingPreferenceId.value = preferenceId

  try {
    await readAssistantResult(
      await assistantRequest(
        `/api/assistant/preferences/${preferenceId}`,
        { method: 'DELETE' }
      )
    )

    // 防止请求期间账号切换后修改新账号的页面状态。
    if (tokenStore.token !== requestToken) {
      return
    }

    preferences.value = preferences.value.filter(
      item => item.id !== preferenceId
    )
    ElMessage.success('偏好已删除')
  } catch (error) {
    ElMessage.error(error.message || '删除偏好失败')
  } finally {
    deletingPreferenceId.value = null
  }
}

// 通过输入框修改偏好，并在后端确认成功后更新页面内容。
const editPreference = async (preference) => {
  if (
    deletingPreferenceId.value !== null ||
    updatingPreferenceId.value !== null
  ) {
    return
  }

  const requestToken = tokenStore.token
  if (!requestToken) {
    ElMessage.warning('请先登录')
    return
  }

  updatingPreferenceId.value = preference.id

  try {
    const { value } = await ElMessageBox.prompt(
      '请输入新的偏好内容',
      '修改音乐偏好',
      {
        inputValue: preference.content,
        inputType: 'text',
        inputValidator: (value) => {
          const content = value?.trim() || ''
          return content.length > 0 && content.length <= 255
        },
        inputErrorMessage: '内容不能为空且不能超过 255 个字符'
      }
    )

    const content = value.trim()
    if (content === preference.content) {
      return
    }

    const result = await readAssistantResult(
      await assistantRequest(
        `/api/assistant/preferences/${preference.id}`,
        {
          method: 'PUT',
          headers: {
            'Content-Type': 'application/json'
          },
          body: JSON.stringify({ content })
        }
      )
    )

    // 请求期间若切换账号，不更新新账号页面中的数据。
    if (tokenStore.token !== requestToken) {
      return
    }

    if (!result?.updated) {
      throw new Error('偏好没有修改成功')
    }

            ElMessage.success('偏好已修改')
    await loadPreferences()
  } catch (error) {
    // 关闭输入框属于正常取消，不显示错误提示。
    if (error === 'cancel' || error === 'close') {
      return
    }

    ElMessage.error(error.message || '修改偏好失败')
  } finally {
    updatingPreferenceId.value = null
  }
}
// 只有真实音频开始播放时才通知后端记录；请求失败不打断音频播放。
const recordPlaybackStart = async (audioId, event) => {
  const player = event.currentTarget

  // 同一段连续播放可能触发多次 play，例如暂停后继续。
  if (!player || playbackRecordedElements.has(player)) {
    return
  }

  playbackRecordedElements.add(player)

  try {
    // 8080 从登录令牌识别用户 ID；前端不提交 userId。
    const response = await assistantRequest(
      `/api/assistant/playback/${audioId}`,
      { method: 'POST' }
    )

    // 此接口返回普通 JSON，不使用聊天接口的 Result 包装结构。
    if (!response.ok) {
      throw new Error(`播放记录请求失败，HTTP ${response.status}`)
    }
  } catch (error) {
    // 允许后续再次触发重试；播放本身继续，不因统计失败而停止。
    playbackRecordedElements.delete(player)
    console.warn('歌曲播放记录未能保存：', error)
  }
}

// 播放完整结束后清除标记；用户再次播放时会记录新的一次。
const clearPlaybackSession = (event) => {
  playbackRecordedElements.delete(event.currentTarget)
}
// 数据库 JSON 字段可能以字符串或数组形式返回，统一转换成数组。
const parseSongRefs = (value) => {
  if (Array.isArray(value)) {
    return value
  }

  if (typeof value !== 'string' || !value.trim()) {
    return []
  }

  try {
    const parsed = JSON.parse(value)
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}
const readConversationMessages = async (conversationId) => {
  return readAssistantResult(await assistantRequest(
    `/api/assistant/conversations/${conversationId}/messages`
  ))
}

const readMessageTaskPlan = (message) => {
  if (message.taskPlanId == null) return null

  return {
    id: message.taskPlanId,
    actionType: message.taskPlanActionType,
    title: message.taskPlanTitle,
    playlistName: message.taskPlanPlaylistName,
    status: message.taskPlanStatus,
    deadline:taskDeadline(message.taskPlanConfirmationRemainingMs),
    confirmationToken: message.taskPlanConfirmationToken ?? null,
    resultPlaylistId: message.taskPlanResultPlaylistId ?? null,
    resultMessage: message.taskPlanResultMessage ?? null,
    errorMessage: message.taskPlanErrorMessage ?? '',
    retryable: message.taskPlanErrorCode === 'EXECUTION_CONNECTION_FAILED'
  }
}

const refreshTaskPlan = async (conversation, plan, requestToken) => {
  const data = await readConversationMessages(conversation.id)
  if (tokenStore.token !== requestToken || plan.status !== 'pending' ||
      !conversation.messages.some(item => item.taskPlan === plan)) {
    return
  }

  const message = data.find(item => item.taskPlanId === plan.id)
  if (message) {
    Object.assign(plan, readMessageTaskPlan(message))
  }
}

// 从数据库读取指定会话的消息，并更新页面状态。
const loadMessages = async (conversation) => {
  const data = await readConversationMessages(conversation.id)

  conversation.messages = data.map(message => ({
    id: message.id,
    traceId: message.traceId,
    feedbackRating: message.feedbackRating ?? null,
    feedbackReason: message.feedbackReason ?? null,
    feedbackDetail: message.feedbackDetail ?? null,
    role: message.role,
    content: message.content,
    songRefs: parseSongRefs(message.songRefs),
    taskPlan: message.taskPlanId == null
      ? null
      : { ...readMessageTaskPlan(message), confirming: false }
  }))
}

// 读取当前登录用户的会话；新账号没有会话时，在后端创建一个。
const loadConversations = async () => {
  const data = await readAssistantResult(
    await assistantRequest('/api/assistant/conversations')
  )

  conversations.value = data.map(item => ({
    ...item,
    messages: []
  }))

  if (conversations.value.length === 0) {
    const created = await readAssistantResult(
      await assistantRequest('/api/assistant/conversations', {
        method: 'POST'
      })
    )

    conversations.value.push({
      ...created,
      messages: []
    })
  }

  activeConversationId.value = conversations.value[0]?.id ?? null

  if (activeConversation.value) {
    await loadMessages(activeConversation.value)
  }
}

const selectConversation = async (conversation, taskId = null) => {
  if (sending.value) {
    ElMessage.info('请等待当前回答完成后再切换会话')
    return
  }

  const requestToken = tokenStore.token
  const sameConversation = activeConversationId.value === conversation.id
  activeConversationId.value = conversation.id
  locatedTaskId.value = taskId

  try {
    await loadMessages(conversation)
    await nextTick()

    if (tokenStore.token !== requestToken ||
        activeConversation.value !== conversation ||
        locatedTaskId.value !== taskId) {
      return
    }

    if (taskId !== null) {
      const container = messagesRef.value
      const target = container?.querySelector('.task-plan--located')
    if (target) {
  const card = target.getBoundingClientRect()
  const viewport = container.getBoundingClientRect()
  const offset = Math.max(8, (container.clientHeight - card.height) / 2)

  container.scrollTo({
    top: container.scrollTop + card.top - viewport.top - offset,
    behavior: sameConversation ? 'smooth' : 'instant'
  })
  return
}

      locatedTaskId.value = null
      ElMessage.info('这条任务卡片暂时无法定位')
    }

    await scrollToBottom()
  } catch (error) {
    if (tokenStore.token === requestToken && activeConversation.value === conversation) {
      ElMessage.error(error.message || '加载聊天记录失败')
    }
  }
}

onMounted(async () => {
  try {
    await loadConversations()
    await loadPreferences()
  } catch (error) {
    ElMessage.error(error.message || '加载音乐助手会话失败')
  }
})
// 登录或退出登录后，清空旧账号页面数据并重新加载当前账号的会话。
watch(
  () => tokenStore.token,
  async (token, previousToken) => {
    // 首次初始化由 onMounted 负责，避免重复请求。
    if (token === previousToken) {
      return
    }

    // 先清理旧账号内容，避免账号切换瞬间看到其他用户的记录。
    conversations.value = []
    activeConversationId.value = null
    draft.value = ''
    preferences.value = []
    preferencesRequestId += 1
    preferencesLoading.value = false
    memoryEnabled.value = null
    memoryAction.value = null
    // 退出登录后不再请求需要身份认证的接口。
    if (!token) {
      return
    }

    try {
      // 新令牌生效后，只加载新账号拥有的会话。
      await loadConversations()
      await loadPreferences()
      await scrollToBottom()
    } catch (error) {
      ElMessage.error(error.message || '重新加载音乐助手会话失败')
    }
  }
)


// 快捷问题分别覆盖关键词搜索、热门推荐、语义检索和歌曲详情。
const quickQuestions = [
  '歌库里有什么歌？',
  '推荐热门歌曲',
  '推荐适合学习的音乐',
  '查询测试歌曲-春日的详细信息'
]


// 转义用户和模型文本中的 HTML 字符，避免直接插入未过滤内容。
const escapeHtml = (value) => {
  return String(value ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#039;')
}

// 展示当前 Agent 使用的基础 Markdown 格式。
// 当前支持粗体和换行，后续可再扩展列表、表格等格式。
const renderMessage = (content) => {
  const escaped = escapeHtml(content)

  return escaped
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/\r?\n/g, '<br>')
}
const scrollToBottom = async () => {
  await nextTick()

  if (messagesRef.value) {
    messagesRef.value.scrollTop = messagesRef.value.scrollHeight
  }
}

const createConversation = async () => {
  // 新建会话会改变当前会话，因此回复期间暂不执行。
  if (sending.value) {
    ElMessage.info('请等待当前回答完成后再新建会话')
    return
  }

  try {
    // 后面的原代码保留。
    const created = await readAssistantResult(
      await assistantRequest('/api/assistant/conversations', {
        method: 'POST'
      })
    )

    const conversation = {
      ...created,
      messages: []
    }

    conversations.value.unshift(conversation)
    activeConversationId.value = conversation.id
  } catch (error) {
    ElMessage.error(error.message || '创建会话失败')
  }
}

// 将最近活动的会话移动到列表顶部。
const moveConversationToTop = (conversationId) => {
  const index = conversations.value.findIndex(
    conversation => conversation.id === conversationId
  )

  // 已经在顶部时不需要重新排列。
  if (index <= 0) {
    return
  }

  const [conversation] = conversations.value.splice(index, 1)
  conversations.value.unshift(conversation)
}
// 一次只处理一个删除请求，避免连续点击发出重复请求。
let deletingConversation = false

const deleteConversation = async (id) => {
  // 防止回答尚未保存时删除会话。
  if (sending.value) {
    ElMessage.info('请等待当前回答完成后再删除会话')
    return
  }

  if (deletingConversation) {
    return
  }

  // 后面的原代码保留。

  if (conversations.value.length <= 1) {
    ElMessage.info('至少保留一个对话')
    return
  }

  deletingConversation = true

  try {
    // assistantRequest 会附上登录令牌，后端据此检查会话归属。
    await readAssistantResult(
      await assistantRequest(`/api/assistant/conversations/${id}`, {
        method: 'DELETE'
      })
    )

    // 等数据库删除成功后，再将会话移出页面列表。
    conversations.value = conversations.value.filter(
      conversation => conversation.id !== id
    )

    // 删除的是当前会话时，切换到剩下的第一条并加载它的消息。
    if (activeConversationId.value === id) {
      const nextConversation = conversations.value[0]
      if (nextConversation) {
        await selectConversation(nextConversation)
      } else {
        activeConversationId.value = null
      }
    }
  } catch (error) {
    ElMessage.error(error.message || '删除对话失败')
  } finally {
    deletingConversation = false
  }
}

const askQuestion = (question) => {
  // 快捷提问同样遵守一次发送一条消息的限制。
  if (sending.value) {
    return
  }

  draft.value = question
  sendMessage()
}

const loadSongDetail = async (selectedAudioId = songIdInput.value) => {
  if (songDetailLoading.value) {
    return
  }

  // 卡片传入歌曲 ID；手动查询时仍读取输入框。
  const audioId = String(selectedAudioId ?? '').trim()

  if (!audioId) {
    ElMessage.warning('请输入歌曲 ID')
    return
  }

  // 同步输入框，方便看到当前查询的歌曲 ID。
  songIdInput.value = audioId

  if (!audioId) {
    ElMessage.warning('请输入歌曲 ID')
    return
  }

  songDetailLoading.value = true
  songDetail.value = null

  try {
    const response = await getSongDetail(audioId)
    songDetail.value = response.data
  } catch (error) {
    const status = error.response?.status

    if (status === 404) {
      ElMessage.warning('没有找到这首歌曲')
    } else {
      ElMessage.error('歌曲详情查询失败，请检查 8082 服务是否运行')
    }
  } finally {
    songDetailLoading.value = false
  }
}

/**
 * 将用户确认的计划发送给 8080 后端。
 * 后端会根据登录凭证识别用户，并验证任务归属和确认令牌。
 */
const confirmPlaylistTask = async (message) => {
  const plan = message?.taskPlan
  const conversation = activeConversation.value
  // 只允许提交仍处于待确认状态的任务，避免重复点击。
  if (!plan || plan.status !== 'pending' || plan.confirming) {
    return
  }

  const requestToken = tokenStore.token
  plan.confirming = true

  try {
    // 避免账号切换后继续提交旧账号页面中的任务。
    if (!requestToken || tokenStore.token !== requestToken) {
      throw new Error('登录状态已变化，请重新登录后操作')
    }

    const response = await assistantRequest(
      `/api/assistant/tasks/${plan.id}/confirm`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json'
        },
        body: JSON.stringify({
          confirmationToken: plan.confirmationToken
        })
      }
    )

    const result = await readAssistantResult(response)

    // 请求期间发生账号切换时，不更新当前页面的任务状态。
    if (tokenStore.token !== requestToken) {
      throw new Error('登录状态已变化，请刷新页面查看任务结果')
    }
if (result.status === 'failed') {
  plan.status = result.status
  plan.retryable = result.retryable === true
  plan.errorMessage = result.message
  plan.confirmationToken = null
  ElMessage.error(result.message)
  return
}
    plan.status = result.status
    plan.resultPlaylistId = result.playlistId
    plan.resultMessage = result.message
    plan.confirmationToken = null

    ElMessage.success(result.message || '歌单创建成功')
   } catch (error) {
    if (tokenStore.token !== requestToken) return

    try {
      if (conversation) {
        await refreshTaskPlan(conversation, plan, requestToken)
      }
    } catch {
      // 读取最新状态失败时，沿用这次确认请求的错误提示。
    }

    if (tokenStore.token !== requestToken) return

    if (plan.status === 'expired') {
      ElMessage.warning('任务已过期，请重新发起')
    } else if (plan.status === 'pending' || plan.status === 'failed') {
      ElMessage.error(plan.errorMessage || error.message || '确认任务失败')
    }
  }finally {
    plan.confirming = false
  }
}
const requestTaskRetry = async (taskId) => {
  const response = await assistantRequest(
    `/api/assistant/tasks/${taskId}/retry`,
    { method: 'POST' }
  )
  return readAssistantResult(response)
}

const applyTaskRetry = (plan, result) => {
  plan.status = result.status
  plan.confirmationToken = result.confirmationToken
  plan.deadline = taskDeadline(result.confirmationRemainingMs)
  plan.retryable = false
  plan.errorMessage = ''
}
const retryMusicTask = async (message) => {
  const plan = message?.taskPlan
  const requestToken = tokenStore.token
  if (!plan || plan.status !== 'failed' || !plan.retryable || plan.confirming || !requestToken) {
    return
  }

  plan.confirming = true
  try {
        const result = await requestTaskRetry(plan.id)
    if (tokenStore.token !== requestToken) {
      return
    }

        applyTaskRetry(plan, result)
  } catch (error) {
    if (tokenStore.token === requestToken) {
      ElMessage.error(error.message || '恢复任务失败')
    }
  } finally {
    plan.confirming = false
  }
}
const retryTaskFromList = async (task) => {
  const panel = taskList.value
  const token = tokenStore.token
  if (!panel || !token || panel.loading || panel.actingTaskId !== null ||
      task.status !== 'failed' || task.retryable !== 1) {
    return
  }

  panel.actingTaskId = task.id
  try {
    const result = await requestTaskRetry(task.id)
    if (tokenStore.token !== token) return

    const conversation = conversations.value.find(item => item.id === task.conversationId)
    const plan = conversation?.messages?.find(item => item.taskPlan?.id === task.id)?.taskPlan
    if (plan) {
      applyTaskRetry(plan, result)
    }

    ElMessage.success('任务已恢复为待确认')
    if (taskList.value === panel) {
      await openTaskList()
    }
  } catch (error) {
    if (tokenStore.token === token) {
      ElMessage.error(error.message || '恢复任务失败')
    }
  } finally {
    panel.actingTaskId = null
  }
}
const requestTaskCancellation = async (taskId) => {
  const response = await assistantRequest(
    `/api/assistant/tasks/${taskId}/cancel`,
    { method: 'POST' }
  )
  return readAssistantResult(response)
}

const cancelTaskFromList = async (task) => {
  const panel = taskList.value
  const token = tokenStore.token
  if (!panel || !token || panel.loading ||
      panel.actingTaskId !== null || task.status !== 'pending') {
    return
  }

  panel.actingTaskId = task.id
  try {
    const result = await requestTaskCancellation(task.id)
    if (tokenStore.token !== token) return

    const conversation = conversations.value.find(item => item.id === task.conversationId)
    const plan = conversation?.messages?.find(item => item.taskPlan?.id === task.id)?.taskPlan
    if (plan) {
      plan.status = result.status
      plan.resultMessage = result.message
      plan.confirmationToken = null
    }

    ElMessage.success(result.message)
    if (taskList.value === panel) {
      await openTaskList()
    }
  } catch (error) {
    if (tokenStore.token === token) {
      ElMessage.error(error.message || '取消任务失败')
    }
  } finally {
    panel.actingTaskId = null
  }
}
const cancelMusicTask = async (message) => {
  const plan = message?.taskPlan
  const requestToken = tokenStore.token
  if (!plan || plan.status !== 'pending' || plan.confirming || !requestToken) {
    return
  }

  plan.confirming = true
  try {
  const result = await requestTaskCancellation(plan.id)
    if (tokenStore.token !== requestToken) {
      return
    }

    plan.status = result.status
    plan.resultMessage = result.message
    plan.confirmationToken = null
    ElMessage.success(result.message)
  } catch (error) {
    if (tokenStore.token === requestToken) {
      ElMessage.error(error.message || '取消任务失败')
    }
  } finally {
    plan.confirming = false
  }
}
const stoppingGeneration = ref(false)
const activeStreamTraceId = ref('')

async function stopAssistantGeneration() {
  const traceId = activeStreamTraceId.value
  if (!traceId || stoppingGeneration.value) return

  stoppingGeneration.value = true
  try {
    const response = await assistantRequest(
      `/api/assistant/conversations/chat/streams/${traceId}`,
      { method: 'DELETE' }
    )

    if (!response.ok && response.status !== 404) {
      throw new Error(`停止生成失败，HTTP ${response.status}`)
    }
  } catch (error) {
    if (activeStreamTraceId.value === traceId) {
      stoppingGeneration.value = false
      ElMessage.error(error.message || '停止生成失败')
    }
  }
}
const sendMessage = async () => {
  // 同时拦截发送按钮、回车和快捷提问触发的重复请求。
  if (sending.value) {
    return
  }
  if (activeConversation.value?.savingModel) {
    ElMessage.info('正在保存会话模型，请稍候')
    return
  }
  const content = draft.value.trim()

  if (!content) {
    return
  }

  if (!activeConversation.value) {
  ElMessage.warning('请等待会话加载完成')
  return
}

// 在第一次 await 前固定本轮请求使用的会话和令牌。
const conversation = activeConversation.value
const conversationId = conversation.id
const conversationToken = tokenStore.token
const conversationMessages = conversation.messages

// 必须在第一次 await 之前设置，连续点击才不会发出多个请求。
sending.value = true

// 保存对象引用，失败且后端未接受请求时可以移除临时消息。
const userMessage = {
  role: 'user',
  content
}

// 使用发送开始时固定的消息数组，避免账号切换后写入新账号页面。
conversationMessages.push(userMessage)
draft.value = ''

// 用 reactive 创建响应式消息，后续收到 SSE 文本片段时，页面才能立即更新。
const answer = reactive({
    // Java 保存回复后，done 事件才会返回这两个字段。
  id: null,
  traceId: null,
  role: 'assistant',
  content: '正在思考…',
  // 流式回答完成前还没有歌曲引用，先初始化为空数组供模板读取。
  songRefs: [],
    // done 事件到达后会把后端生成的待确认任务放在这里。
  taskPlan: null
})
conversationMessages.push(answer)



  try {
    // 将异步操作放进 try，确保异常时也能释放发送状态。
    await scrollToBottom()

// 登录状态发生变化时，终止本轮请求，避免跨账号发送。
if (tokenStore.token !== conversationToken) {
  throw new Error('登录状态已变化，请重新发送消息')
}

const response = await assistantRequest(
  `/api/assistant/conversations/${conversationId}/chat/stream`,
  {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream'
    },
    body: JSON.stringify({ message: content })
  }
)

if (!response.ok) {
  throw new Error(`请求失败，HTTP ${response.status}`)
}



 if (conversation.title === '新对话') {
  conversation.title = content.slice(0, 100)
}

// 使用本轮请求的会话 ID更新列表顺序。
moveConversationToTop(conversationId)

if (!response.body) {
      throw new Error('服务器没有返回流式数据')
    }

    answer.content = ''
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''

  // 收到后端 done 事件，才确认本轮回答已经完成。
  let receivedDone = false

    while (true) {
      const { value, done } = await reader.read()

      if (done) {
  // reader 的 done 只表示连接结束，不能证明回答完整。
  // 缺少后端完成事件时，进入现有 catch，清理临时回答并提示用户。
  if (!receivedDone) {
    throw new Error('回答连接已结束，但未收到完成确认，请刷新查看聊天记录')
  }

  break
}

      buffer += decoder.decode(value, { stream: true })
      const frames = buffer.split(/\r?\n\r?\n/)
      buffer = frames.pop() || ''

      for (const frame of frames) {
        const eventMatch = frame.match(/^event:\s*(.+)$/m)
        const dataMatch = frame.match(/^data:\s*(.+)$/m)
        const eventName = eventMatch?.[1]?.trim()
        const data = dataMatch?.[1]

        if (!data) {
          continue
        }

        const payload = JSON.parse(data)

        if (eventName === 'start') {
  activeStreamTraceId.value = payload.traceId || ''
} else if (eventName === 'cancelled') {
  answer.id = payload.messageId
  answer.content = payload.answer
  receivedDone = true
} else if (eventName === 'delta') {
          answer.content += payload.content || ''
          await scrollToBottom()
        } else if (eventName === 'error') {
          throw new Error(payload.message || payload.msg || 'AI 助手请求失败')
       } else if (eventName === 'done') {
        answer.id = payload.messageId
        answer.traceId = payload.traceId
        answer.content = payload.answer || answer.content || 'AI 没有返回文本回答'

// 保存本轮歌曲引用，页面立即显示歌曲卡片。
answer.songRefs = Array.isArray(payload.songs) ? payload.songs : []
// 保存后端返回的待确认计划，模板会据此显示确认入口。
answer.taskPlan = payload.taskPlan
  ? {
      ...payload.taskPlan,
      deadline: taskDeadline(payload.taskPlan.confirmationRemainingMs),
      confirming: false
    }
  : null

// 标记本轮已完成，后续连接正常结束时不会误报。
receivedDone = true
        }
      }
    }
 } catch (error) {
// 只有令牌没有变化时，才允许重新读取原会话，避免跨账号读取。
const currentConversation =
  tokenStore.token === conversationToken
    ? conversation
    : null

  try {
    if (currentConversation) {
      // 后端可能已经保存用户消息，重新读取后即可恢复准确状态。
      await loadMessages(currentConversation)
    }
  } catch (syncError) {
    // 连数据库也无法读取时，只移除未持久化的助手占位消息。
    const answerIndex = messages.value.indexOf(answer)

    if (answerIndex >= 0) {
      messages.value.splice(answerIndex, 1)
    }

    ElMessage.error(
      `请求失败，聊天记录同步失败：${syncError.message || '请刷新页面重试'}`
    )
  }

  ElMessage.error(
    `请求失败：${error.message || '请稍后重试'}`
  )
} finally {
    // 无论正常结束还是发生异常，都恢复发送和会话操作。
    sending.value = false
    activeStreamTraceId.value = ''
stoppingGeneration.value = false
        if (tokenStore.token === conversationToken) {
      void loadDailyQuota()
    }
  }

  await scrollToBottom()
}
</script>

<style scoped>
.music-page {
  min-height: calc(100vh - 72px);
  padding: 36px 8%;
  background: #f6f7f9;
}

.music-intro {
  display: flex;
  align-items: center;
  gap: 18px;
  max-width: 1180px;
  margin: 0 auto 22px;
  padding: 26px 30px;
  border-radius: 12px;
  color: #fff;
  background: linear-gradient(135deg, #ef6b97, #8d65d8);
  box-shadow: 0 12px 30px rgba(125, 84, 180, 0.2);
}

.music-intro-icon {
  display: grid;
  place-items: center;
  width: 58px;
  height: 58px;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.2);
  font-size: 30px;
}

.music-intro p {
  margin: 0 0 4px;
  font-size: 11px;
  letter-spacing: 2px;
  opacity: 0.8;
}

.music-intro h1 {
  margin: 0 0 6px;
  color: #fff;
  font-size: 28px;
}

.music-intro span {
  font-size: 14px;
  opacity: 0.82;
}

.music-layout {
  display: grid;
  grid-template-columns: 230px minmax(0, 1fr);
  gap: 18px;
  max-width: 1180px;
  min-height: 620px;
  margin: 0 auto;
}

.conversation-panel,
.chat-panel {
  border: 1px solid #ececf1;
  border-radius: 12px;
  background: #fff;
  box-shadow: 0 8px 24px rgba(30, 30, 50, 0.06);
}

.conversation-panel {
  padding: 16px;
}

.new-conversation {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  padding: 10px;
  border: 0;
  border-radius: 8px;
  color: #fff;
  background: #fb7299;
  cursor: pointer;
}

.conversation-list {
  display: grid;
  gap: 8px;
  margin-top: 16px;
}

.conversation-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 10px;
  border: 1px solid transparent;
  border-radius: 8px;
  color: #61666d;
  background: #f7f7f8;
  text-align: left;
  cursor: pointer;
}

.conversation-item.active {
  border-color: #ff8eac;
  color: #fb7299;
  background: #fff1f5;
}

.delete-conversation {
  flex: 0 0 auto;
}

.chat-panel {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 22px;
}

.chat-messages {
  flex: 1;
  min-height: 430px;
  max-height: 58vh;
  overflow-y: auto;
  padding: 8px;
}

.chat-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  max-width: 80%;
  margin-bottom: 18px;
}

.task-plan--located {
  outline: 2px solid #c43e68;
  outline-offset: 2px;
  border-radius: 6px;
}

.chat-row.user {
  flex-direction: row-reverse;
  margin-left: auto;
}

.message-avatar {
  display: grid;
  place-items: center;
  flex: 0 0 36px;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  color: #fb7299;
  background: #fff0f4;
  font-weight: 700;
}

.chat-row.user .message-avatar {
  color: #fff;
  background: #fb7299;
}

.chat-bubble {
  padding: 12px 15px;
  border-radius: 6px 16px 16px 16px;
  color: #18191c;
  background: #f6f7f8;
  line-height: 1.7;
  white-space: pre-wrap;
}

.chat-row.user .chat-bubble {
  border-radius: 16px 6px 16px 16px;
  color: #fff;
  background: #fb7299;
}

.quick-questions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 14px 0;
}

.quick-questions button {
  padding: 7px 11px;
  border: 1px solid #ffd1dc;
  border-radius: 999px;
  color: #d94f76;
  background: #fff8fa;
  cursor: pointer;
}
.conversation-model {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  margin-bottom: 14px;
  font-size: 14px;
}

.conversation-model {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  min-width: 0;
  gap: 6px 10px;
  font-size: 14px;
}

.conversation-model .el-select {
  width: 170px;
  max-width: 100%;
}

.chat-input-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 10px;
  padding-top: 14px;
  border-top: 1px solid #f0f1f2;
}

.chat-input-actions {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
}

.chat-input-actions > .send-button {
  flex-shrink: 0;
}

.chat-input-row textarea {
  min-width: 0;
  resize: none;
  min-height: 42px;
  max-height: 120px;
  padding: 11px 13px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  outline: none;
  color: #18191c;
  font: inherit;
}

.chat-input-row textarea:focus {
  border-color: #fb7299;
  box-shadow: 0 0 0 2px rgba(251, 114, 153, 0.12);
}

.send-button {
  display: flex;
  align-items: center;
  gap: 5px;
  min-height: 42px;
  padding: 0 16px;
  border: 0;
  border-radius: 8px;
  color: #fff;
  background: #fb7299;
  cursor: pointer;
}

.send-button:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

@media (max-width: 800px) {
  .music-page {
    padding: 22px 16px;
  }

  .music-layout {
    grid-template-columns: 1fr;
  }

  .conversation-panel {
    min-height: auto;
  }

  .conversation-list {
    display: flex;
    overflow-x: auto;
  }

  .conversation-item {
    min-width: 150px;
  }
}


.song-detail-panel {
  margin: 16px 0;
  padding: 16px;
  border: 1px solid #eee;
  border-radius: 10px;
  background: #fafafa;
}

.song-detail-header {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.song-detail-header span {
  color: #999;
  font-size: 13px;
}

.song-detail-form {
  display: flex;
  gap: 8px;
}

.song-detail-form input {
  width: 140px;
  padding: 8px 10px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
}

.song-detail-form button {
  padding: 8px 14px;
  border: 0;
  border-radius: 6px;
  color: #fff;
  background: #8d65d8;
  cursor: pointer;
}

.song-detail-form button:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

.song-detail-result {
  margin-top: 14px;
  padding: 12px;
  border-radius: 8px;
  background: #fff;
}

.song-detail-result p {
  margin: 6px 0;
}

.song-reference-list {
  display: grid;
  gap: 8px;
  margin-top: 10px;
}

.song-reference {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 12px;
  width: 100%;
  padding: 10px 12px;
  border: 1px solid #ececf1;
  border-radius: 6px;
  color: inherit;
  background: #fff;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.song-reference:hover {
  border-color: #fb7299;
}

.song-reference:disabled {
  cursor: wait;
  opacity: 0.65;
}

.song-reference span {
  color: #666;
}

.song-reference .song-reference-action {
  margin-left: auto;
  color: #d94f76;
}

.song-reference span {
  color: #666;
}

.song-reference {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(220px, 280px);
  align-items: center;
  gap: 8px;
  padding: 8px;
  border: 1px solid #ececf1;
  border-radius: 6px;
  background: #fff;
}

.song-reference-detail {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 12px;
  min-width: 0;
  padding: 8px 4px;
  border: 0;
  color: inherit;
  background: transparent;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.song-reference-detail:hover {
  color: #d94f76;
}

.song-reference-detail:disabled {
  cursor: wait;
  opacity: 0.65;
}

.song-reference-detail span {
  color: #666;
}

.song-reference-detail .song-reference-action {
  margin-left: auto;
  color: #d94f76;
}

.song-reference-player {
  width: 100%;
  height: 40px;
}

@media (max-width: 720px) {
  .song-reference {
    grid-template-columns: minmax(0, 1fr);
  }
}

.preference-panel {
  margin: 8px 0 16px;
  padding: 14px 16px;
  border: 1px solid #ececf1;
  border-radius: 8px;
  background: #fff;
}

.preference-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 32px;
  color: #303133;
}

.preference-refresh,
.preference-refresh,
.preference-edit,
.preference-delete {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border: 0;
  border-radius: 6px;
  color: #606266;
  background: transparent;
  cursor: pointer;
}

.preference-refresh:hover,
.preference-edit:hover,
.preference-delete:hover {
  color: #d94f76;
  background: #fff1f5;
}

.preference-refresh:disabled,
.preference-edit:disabled,
.preference-delete:disabled {
  cursor: wait;
  opacity: 0.55;
}

.preference-item {
  display: grid;
  grid-template-columns: 48px minmax(0, 1fr) 32px 32px;
  align-items: center;
  gap: 10px;
  min-height: 42px;
  padding: 4px 6px;
  border-top: 1px solid #f0f1f2;
}

.preference-refresh:hover,
.preference-delete:hover {
  color: #d94f76;
  background: #fff1f5;
}

.preference-refresh:disabled,
.preference-delete:disabled {
  cursor: wait;
  opacity: 0.55;
}

.preference-empty {
  margin: 10px 0 2px;
  color: #909399;
  font-size: 14px;
}

.preference-list {
  display: grid;
  gap: 6px;
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
}

.preference-item {
  display: grid;
grid-template-columns: 48px minmax(0, 1fr) 32px 32px;
  align-items: center;
  gap: 10px;
  min-height: 42px;
  padding: 4px 6px;
  border-top: 1px solid #f0f1f2;
}

.preference-type {
  color: #909399;
  font-size: 13px;
}

.preference-content {
  min-width: 0;
  overflow-wrap: anywhere;
  color: #303133;
}
</style>