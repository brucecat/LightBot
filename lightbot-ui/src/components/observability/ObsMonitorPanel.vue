<template>
  <div class="obs-monitor">
    <div class="monitor-stats">
      <div class="mstat"><span>待处理异常</span><b>{{ overview.openAnomalies ?? '-' }}</b></div>
      <div class="mstat critical"><span>严重异常</span><b>{{ overview.criticalAnomalies ?? '-' }}</b></div>
      <div class="mstat"><span>待标注 BadCase</span><b>{{ overview.pendingBadCases ?? '-' }}</b></div>
      <div class="mstat"><span>费用基线（¥/次）</span><b :title="costDetail(overview.baseline?.avg_tokens)">{{ formatCost(overview.baseline?.avg_tokens) }}</b></div>
      <div class="mstat"><span>耗时 P95 基线</span><b>{{ formatDuration(overview.baseline?.p95_duration) }}</b></div>
    </div>

    <div class="monitor-toolbar">
      <a-radio-group v-model:value="subTab" button-style="solid" size="small">
        <a-radio-button value="anomaly">异常事件</a-radio-button>
        <a-radio-button value="badcase">BadCase 池</a-radio-button>
      </a-radio-group>
      <a-select v-if="subTab === 'anomaly'" v-model:value="typeFilter" placeholder="异常类型" style="width: 160px" allowClear @change="loadAll">
        <a-select-option value="timeout">编排超时</a-select-option>
        <a-select-option value="retry_storm">重试风暴/循环</a-select-option>
        <a-select-option value="token_spike">Token 异常</a-select-option>
        <a-select-option value="quality">质量异常</a-select-option>
      </a-select>
      <a-button size="small" @click="loadAll"><ReloadOutlined /> 刷新</a-button>
      <span class="monitor-hint">工程类异常仅告警；质量类异常自动入池 BadCase，需人工裁决后沉淀黄金集</span>
    </div>

    <a-table v-if="subTab === 'anomaly'" :columns="anomalyColumns" :data-source="anomalies" row-key="id" size="small" :pagination="anomalyPagination" :loading="loading" @change="onAnomalyChange">
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'type'">
          <span>{{ typeLabel(record.anomalyType) }}</span>
        </template>
        <template v-if="column.key === 'severity'">
          <a-tag :color="record.severity === 'critical' ? 'red' : 'orange'">{{ record.severity }}</a-tag>
        </template>
        <template v-if="column.key === 'value'">
          {{ record.metricValue ?? '-' }} <span v-if="record.thresholdValue" class="muted">/ 阈值 {{ record.thresholdValue }}</span>
        </template>
        <template v-if="column.key === 'trace'">
          <a v-if="record.sessionId" @click="openTrace(record)">{{ record.sessionId }} / {{ record.traceId }}</a>
          <span v-else>-</span>
        </template>
        <template v-if="column.key === 'status'">
          <a-tag :color="statusColor(record.status)">{{ statusLabel(record.status) }}</a-tag>
        </template>
        <template v-if="column.key === 'source'">
          <a-tag>{{ record.source }}</a-tag>
        </template>
        <template v-if="column.key === 'action'">
          <div class="row-actions">
            <a v-if="record.status === 'OPEN'" @click="handle(record.id, 'ACKED')">确认</a>
            <a v-if="record.status === 'OPEN'" @click="handle(record.id, 'IGNORED')">忽略</a>
            <a v-if="record.status === 'OPEN'" @click="convert(record.id)">入 BadCase</a>
            <a v-else @click="openTrace(record)">回放</a>
          </div>
        </template>
      </template>
    </a-table>

    <a-table v-else :columns="badCaseColumns" :data-source="badCases" row-key="id" size="small" :pagination="badCasePagination" :loading="loading" @change="onBadCaseChange">
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'input'">
          <span class="case-input">{{ truncate(record.input, 60) }}</span>
        </template>
        <template v-if="column.key === 'status'">
          <a-tag :color="badCaseStatusColor(record.status)">{{ badCaseStatusLabel(record.status) }}</a-tag>
        </template>
        <template v-if="column.key === 'action'">
          <div class="row-actions">
            <a v-if="record.status === 'PENDING'" @click="labelCase(record.id, 'LABELED')">标注完成</a>
            <a v-if="record.status !== 'IN_DATASET'" @click="openDatasetModal(record)">入黄金集</a>
            <a v-if="record.sessionId" @click="openTrace(record)">回放</a>
          </div>
        </template>
      </template>
    </a-table>

    <a-modal v-model:open="datasetModalVisible" title="转入黄金集" ok-text="确认转入" @ok="submitDatasetModal" :confirm-loading="datasetSubmitting">
      <div class="dataset-form">
        <div class="form-row">
          <label>目标数据集</label>
          <a-select v-model:value="datasetForm.datasetId" placeholder="选择评测数据集" style="width:100%"
            :options="datasetOptions.map(d => ({ value: d.id, label: d.name }))" />
        </div>
        <div class="form-row">
          <label>期望输出（参考答案）</label>
          <a-textarea v-model:value="datasetForm.expectedOutput" :rows="4" placeholder="人工标注该 BadCase 的正确回答" />
        </div>
      </div>
    </a-modal>

    <a-drawer v-model:open="replayVisible" width="80vw" placement="right" title="异常现场回放">
      <div v-if="replayTrace">
        <a-descriptions :column="2" size="small" bordered style="margin-bottom:16px">
          <a-descriptions-item label="Session">{{ replayTrace.sessionId }}</a-descriptions-item>
          <a-descriptions-item label="Request">{{ replayTrace.requestId }}</a-descriptions-item>
          <a-descriptions-item label="用户提问" :span="2">{{ replayTrace.userQuestion || '-' }}</a-descriptions-item>
          <a-descriptions-item label="回答" :span="2">{{ replayTrace.displayContent || '-' }}</a-descriptions-item>
        </a-descriptions>
        <ObservabilityThreadTimeline v-if="replayTimeline" :data="replayTimeline" />
      </div>
      <div v-else class="empty">无关联 trace 快照</div>
    </a-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { message, Modal } from 'ant-design-vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import ObservabilityThreadTimeline from './ObservabilityThreadTimeline.vue'
import { getAnomalies, getBadCases, getMonitorOverview, handleAnomaly, convertToBadCase, updateBadCase, convertBadCaseToDataset } from '../../api/obsMonitor'
import { getEvalDatasets } from '../../api/evalDataset'
import { getThreadTimeline } from '../../api/observability'
import { formatTime } from '../../utils/format'
import { formatCost, costDetail } from '../../utils/cost'

const router = useRouter()
const windowWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1200)
const subTab = ref('anomaly')
const typeFilter = ref(undefined)
const loading = ref(false)
const overview = ref({})
const anomalies = ref([])
const badCases = ref([])
const anomalyPagination = reactive({ current: 1, pageSize: 20, total: 0, showSizeChanger: true })
const badCasePagination = reactive({ current: 1, pageSize: 20, total: 0, showSizeChanger: true })

const replayVisible = ref(false)
const replayTrace = ref(null)
const replayTimeline = ref(null)

const datasetModalVisible = ref(false)
const datasetSubmitting = ref(false)
const datasetOptions = ref([])
const datasetForm = reactive({ badCaseId: null, datasetId: null, expectedOutput: '' })

const anomalyColumns = [
  { title: '类型', key: 'type', width: 130 },
  { title: '级别', key: 'severity', width: 90 },
  { title: '指标值 / 阈值', key: 'value', width: 180 },
  { title: '节点', dataIndex: 'spanName', key: 'spanName', width: 160 },
  { title: 'Trace', key: 'trace', width: 180 },
  { title: '详情', dataIndex: 'detail', key: 'detail', ellipsis: true },
  { title: '来源', key: 'source', width: 90 },
  { title: '状态', key: 'status', width: 100 },
  { title: '时间', key: 'createTime', width: 150 },
  { title: '操作', key: 'action', width: 170 },
]
const badCaseColumns = [
  { title: '用户提问', key: 'input' },
  { title: '原因', dataIndex: 'reason', key: 'reason', width: 260, ellipsis: true },
  { title: '级别', dataIndex: 'severity', key: 'severity', width: 90 },
  { title: '状态', key: 'status', width: 110 },
  { title: '时间', key: 'createTime', width: 150 },
  { title: '操作', key: 'action', width: 180 },
]

onMounted(loadAll)

async function loadAll() {
  loading.value = true
  try {
    const [ov, a, b] = await Promise.all([
      getMonitorOverview(),
      getAnomalies({ pageNum: anomalyPagination.current, pageSize: anomalyPagination.pageSize, type: typeFilter.value || undefined }),
      getBadCases({ pageNum: badCasePagination.current, pageSize: badCasePagination.pageSize }),
    ])
    overview.value = ov.data || {}
    anomalies.value = a.data?.records || []
    anomalyPagination.total = a.data?.total || 0
    badCases.value = b.data?.records || []
    badCasePagination.total = b.data?.total || 0
  } catch (e) {
    message.error('加载监控数据失败：' + (e.message || '未知错误'))
  } finally {
    loading.value = false
  }
}

function onAnomalyChange(p) { anomalyPagination.current = p.current; anomalyPagination.pageSize = p.pageSize; loadAll() }
function onBadCaseChange(p) { badCasePagination.current = p.current; badCasePagination.pageSize = p.pageSize; loadAll() }

async function handle(id, status) {
  await handleAnomaly(id, status); message.success('已处理'); loadAll()
}

function convert(id) {
  Modal.confirm({
    title: '转为 BadCase',
    content: '质量类异常会带 traceID 快照入池，后续需人工裁决是否沉淀为黄金集。',
    onOk: async () => {
      await convertToBadCase(id, { reason: '人工确认的可观测异常' })
      message.success('已入 BadCase 池'); loadAll()
    },
  })
}

async function labelCase(id, status) {
  await updateBadCase(id, { status }); message.success('状态已更新'); loadAll()
}

async function openDatasetModal(record) {
  datasetForm.badCaseId = record.id
  datasetForm.datasetId = null
  datasetForm.expectedOutput = ''
  try {
    const res = await getEvalDatasets({ pageNum: 1, pageSize: 100 })
    datasetOptions.value = res.data?.records || res.data?.list || res.data || []
  } catch (e) {
    datasetOptions.value = []
  }
  datasetModalVisible.value = true
}

async function submitDatasetModal() {
  if (!datasetForm.datasetId) { message.warning('请选择目标数据集'); return }
  datasetSubmitting.value = true
  try {
    await convertBadCaseToDataset(datasetForm.badCaseId, {
      datasetId: datasetForm.datasetId,
      expectedOutput: datasetForm.expectedOutput,
    })
    message.success('已转入黄金集'); datasetModalVisible.value = false; loadAll()
  } catch (e) {
    message.error('转入失败：' + (e?.response?.data?.message || e.message || '未知错误'))
  } finally {
    datasetSubmitting.value = false
  }
}

async function openTrace(record) {
  if (!record.sessionId) return
  replayVisible.value = true
  replayTrace.value = { sessionId: record.sessionId, requestId: record.requestId }
  replayTimeline.value = null
  try {
    const res = await getThreadTimeline(record.sessionId)
    replayTimeline.value = res.data
    const t = res.data?.traces?.find(x => x.requestId === record.requestId)
    if (t) replayTrace.value = {
      ...replayTrace.value,
      userQuestion: t.userQuestion,
      displayContent: t.spans?.find(s => s.name === 'ai_reasoning')?.attributes?.content || '',
    }
  } catch (e) { message.error('回放失败：' + e.message) }
}

function typeLabel(t) { return { timeout: '编排超时', retry_storm: '重试风暴/循环', token_spike: 'Token 异常', quality: '质量异常' }[t] || t }
function statusColor(s) { return { OPEN: 'red', ACKED: 'blue', CONVERTED: 'green', IGNORED: 'default' }[s] || 'default' }
function statusLabel(s) { return { OPEN: '待处理', ACKED: '已确认', CONVERTED: '已入池', IGNORED: '已忽略' }[s] || s }
function badCaseStatusColor(s) { return { PENDING: 'orange', LABELED: 'blue', IN_DATASET: 'green', IGNORED: 'default' }[s] || 'default' }
function badCaseStatusLabel(s) { return { PENDING: '待标注', LABELED: '已标注', IN_DATASET: '已入黄金集', IGNORED: '已忽略' }[s] || s }
function formatNumber(v) { return v == null ? '-' : Number(v).toFixed(0) }
function formatDuration(ms) { const n = Number(ms || 0); return n < 1000 ? n.toFixed(0) + 'ms' : (n / 1000).toFixed(2) + 's' }
function truncate(s, n) { const str = String(s ?? ''); return str.length > n ? str.slice(0, n) + '…' : str }
</script>

<style scoped>
.obs-monitor { font-size: 13px; }
.monitor-stats { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 10px; margin-bottom: 14px; }
.mstat { border: 1px solid var(--color-border); border-radius: 8px; padding: 10px 12px; display: flex; flex-direction: column; gap: 4px; }
.mstat span { font-size: 11px; color: var(--color-text-secondary); }
.mstat b { font-size: 19px; }
.mstat.critical b { color: var(--color-error); }
.monitor-toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; flex-wrap: wrap; }
.monitor-hint { font-size: 12px; color: var(--color-text-secondary); margin-left: auto; }
.muted { color: var(--color-text-secondary); }
.row-actions { display: flex; gap: 8px; }
.case-input { font-size: 12px; }
.empty { padding: 60px 0; text-align: center; color: var(--color-text-secondary); }
.dataset-form { display: flex; flex-direction: column; gap: 16px; padding: 8px 0; }
.dataset-form .form-row { display: flex; flex-direction: column; gap: 6px; }
.dataset-form .form-row label { font-size: 13px; color: var(--color-text-secondary); }
</style>
