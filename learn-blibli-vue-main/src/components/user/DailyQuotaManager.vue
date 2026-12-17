    <template>
  <section aria-labelledby="quota-title">
    <h2 id="quota-title">费用保护</h2>

    <el-form inline @submit.prevent="findUsers">
      <el-form-item label="用户名或昵称">
        <el-input v-model="userKeyword" :disabled="busy" />
      </el-form-item>
      <el-form-item>
        <el-button native-type="submit" :loading="pending === 'search'" :disabled="busy">
          搜索
        </el-button>
      </el-form-item>
    </el-form>

    <el-form-item v-if="matchedUsers.length" label="选择账号">
      <el-select
        v-model="userId"
        placeholder="请选择要管理的账号"
        :disabled="busy"
        @change="loadQuota"
      >
        <el-option
          v-for="user in matchedUsers"
          :key="user.id"
          :label="(user.nickname ? user.nickname + ' · ' : '') + user.username + ' (#' + user.id + ')'"
          :value="String(user.id)"
        />
      </el-select>
    </el-form-item>

    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />

    <template v-if="selectedQuota">
      <p>
        {{ selectedQuota.date }} · {{ selectedQuota.requestCount }} 次请求 ·
        输入 {{ selectedQuota.inputTokens }} / 输出 {{ selectedQuota.outputTokens }} Token
      </p>
      <p v-if="selectedQuota.enabled">
        已用 {{ selectedQuota.usedCost }} · 生效上限 {{ selectedQuota.dailyLimit }} ·
        剩余 {{ selectedQuota.remainingCost }}
      </p>
      <p v-else>当前未启用费用拦截</p>

            <p>今日拦截 {{ selectedQuota.blockedCount }} 次</p>
      <el-form label-position="top" @submit.prevent="saveQuota">
        <el-form-item v-for="field in quotaFields" :key="field.key" :label="field.label">
          <el-input
            v-model="quotaInputs[field.key]"
            :inputmode="field.key === 'dailyCostLimit' ? 'decimal' : 'numeric'"
            :placeholder="field.effective ? '生效上限：' + selectedQuota[field.effective] : '使用默认上限'"
            :disabled="busy"
          />
        </el-form-item>
        <p>留空继承默认设置。每日 Token 上限填 0 表示不限。</p>
        <el-form-item>
          <el-button type="primary" native-type="submit" :disabled="busy" :loading="pending === 'save'">
            保存
          </el-button>
          <el-button
            :disabled="busy || !hasCustomQuota"
            :loading="pending === 'reset'"
            @click="resetQuota"
          >
            恢复默认
          </el-button>
        </el-form-item>
      </el-form>
    </template>

    <p v-if="notice" role="status">{{ notice }}</p>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useTokenStore } from '../../stores/token.js'
import request from '../../utils/request.js'
import { searchUsers } from '../../api/search.js'
const tokenStore = useTokenStore()
const endpoint = '/assistant/admin/usage/quotas/'
const userKeyword = ref('')
const matchedUsers = ref([])
const userId = ref('')
const loadedUserId = ref('')
const quota = ref(null)
const quotaFields = [
  { key: 'dailyCostLimit', configured: 'configuredDailyLimit', label: '每日费用上限' },
  { key: 'requestsPerMinute', configured: 'configuredRequestsPerMinute', effective: 'requestsPerMinute',
    label: '每分钟请求上限', min: 1, max: 600 },
  { key: 'concurrentStreams', configured: 'configuredConcurrentStreams', effective: 'concurrentStreams',
    label: '同时生成数上限', min: 1, max: 20 },
  { key: 'dailyTokenLimit', configured: 'configuredDailyTokenLimit', effective: 'dailyTokenLimit',
    label: '每日 Token 上限', min: 0, max: 100000000 }
]
const quotaInputs = ref({})
const pending = ref('')
const error = ref('')
const notice = ref('')
let operationId = 0

const busy = computed(() => pending.value !== '')
const selectedQuota = computed(() =>
  userId.value.trim() === loadedUserId.value ? quota.value : null
)

const hasCustomQuota = computed(() =>
  quotaFields.some(field => selectedQuota.value?.[field.configured] != null)
)

watch(() => tokenStore.token, () => {
  operationId += 1
    userKeyword.value = ''
  matchedUsers.value = []
  userId.value = ''
  loadedUserId.value = ''
  quota.value = null
  quotaInputs.value = {}
  pending.value = ''
  error.value = ''
  notice.value = ''
}, { flush: 'sync' })

async function runAction(action, work) {
  if (busy.value || !tokenStore.token) return
  const id = ++operationId
  const isCurrent = () => id === operationId
  pending.value = action
  error.value = ''
  notice.value = ''
  try {
    await work(isCurrent)
  } catch (cause) {
    if (isCurrent()) {
      error.value = cause.response?.data?.message || cause.message || '额度操作失败'
    }
  } finally {
    if (isCurrent()) pending.value = ''
  }
}

async function readQuota(id, isCurrent) {
  const { data: result } = await request.get(endpoint + id)
  if (result?.code !== 200 || typeof result.data?.enabled !== 'boolean') {
    throw new Error(result?.message || '无法读取额度')
  }
  if (!isCurrent()) return
  quota.value = result.data
  loadedUserId.value = id
    quotaInputs.value = Object.fromEntries(quotaFields.map(field => [
    field.key, String(result.data[field.configured] ?? '')
  ]))
}

function findUsers() {
  const keyword = userKeyword.value.trim()
  if (!keyword) {
    notice.value = ''
    error.value = '请输入用户名或昵称'
    return
  }

  return runAction('search', async isCurrent => {
    matchedUsers.value = []
    userId.value = ''
    loadedUserId.value = ''
    quota.value = null
    quotaInputs.value = {}

    const { data: result } = await searchUsers({ keyword, pageSize: 20 })
    if (!isCurrent()) return
    if (result?.code !== 200 || !Array.isArray(result.data?.items)) {
      throw new Error(result?.message || '搜索用户失败')
    }

    matchedUsers.value = result.data.items
    if (matchedUsers.value.length === 0) {
      notice.value = '没有找到匹配的账号'
    } else if (result.data.total > matchedUsers.value.length) {
      notice.value = '只显示前 20 条。输入更完整的用户名或昵称可缩小范围。'
    }
  })
}
function loadQuota() {
  const id = userId.value.trim()
  if (!/^[1-9]\d{0,18}$/.test(id)) {
    notice.value = ''
    error.value = '请输入有效的用户 ID'
    return
  }
  return runAction('load', async isCurrent => {
    quota.value = null
    await readQuota(id, isCurrent)
  })
}
function saveQuota() {
  if (busy.value || !selectedQuota.value) return
  const values = {}
  for (const field of quotaFields) {
    const raw = (quotaInputs.value[field.key] ?? '').trim()
    if (raw === '') {
      values[field.key] = null
      continue
    }
    if (field.key === 'dailyCostLimit') {
      if (!/^\d{1,10}(\.\d{1,8})?$/.test(raw)) {
        notice.value = ''
        error.value = '每日费用上限须为非负金额，最多 8 位小数。'
        return
      }
      values[field.key] = raw
    } else {
      const value = Number(raw)
      if (!/^\d+$/.test(raw) || value < field.min || value > field.max) {
        notice.value = ''
        error.value = field.label + '须为 ' + field.min + '～' + field.max + ' 的整数。'
        return
      }
      values[field.key] = value
    }
  }
  return updateQuota(values, 'save')
}

function resetQuota() {
  const values = Object.fromEntries(quotaFields.map(field => [field.key, null]))
  return updateQuota(values, 'reset')
}

function updateQuota(values, action) {
  if (!selectedQuota.value) return
  const id = loadedUserId.value
  return runAction(action, async isCurrent => {
    const { data: result } = await request.put(endpoint + id, values)
    if (!isCurrent()) return
    if (result?.code !== 200) {
      throw new Error(result?.message || '额度保存失败')
    }
    notice.value = action === 'reset' ? '已恢复默认上限' : '账号配额已保存'
    quota.value = null
    await readQuota(id, isCurrent)
  })
}
</script>