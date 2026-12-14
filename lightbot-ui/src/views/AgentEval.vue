<template>
  <div class="agent-eval-page">
    <div class="page-head">
      <div>
        <h2 class="page-title">Agent / Skill 评测</h2>
        <p class="page-sub">版本化运行 · 轨迹与门禁 · 上线报告 · 前后对比 · 报告导出（与 RAG 评测独立）</p>
      </div>
      <div class="head-actions">
        <a-select v-model:value="compareBase" placeholder="基线运行" style="width: 230px" :options="runOptions" show-search option-filter-prop="label" />
        <span class="compare-arrow">→</span>
        <a-select v-model:value="compareTarget" placeholder="对比运行" style="width: 230px" :options="runOptions" show-search option-filter-prop="label" />
        <a-button type="primary" :disabled="!compareBase || !compareTarget" :loading="compareLoading" @click="handleCompare">
          <BarChartOutlined /> 指标对比
        </a-button>
        <button class="btn-outline" @click="loadRuns"><ReloadOutlined :spin="loading" /> 刷新</button>
      </div>
    </div>

    <div v-if="compareResult" class="compare-panel card-surface">
      <div class="compare-head">
        <div>
          <span class="compare-title">版本指标对比</span>
          <span class="compare-desc">
            {{ compareResult.baseName }} (Skill {{ compareResult.baseSkillVersion || '-' }}) →
            {{ compareResult.targetName }} (Skill {{ compareResult.targetSkillVersion || '-' }})
          </span>
        </div>
        <a-tag :color="decisionColor(compareResult.decision)">{{ compareResult.decision }}</a-tag>
      </div>
      <a-table :columns="diffColumns" :data-source="compareResult.diffs || []" row-key="metric" size="small" :pagination="false">
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'metric'">
            <span class="metric-name">{{ metricLabel(record.metric) }}</span>
            <span class="metric-key">{{ record.metric }}</span>
          </template>
          <template v-if="column.key === 'trend'">
            <a-tag :color="trendColor(record.trend)">{{ trendLabel(record.trend) }}</a-tag>
          </template>
          <template v-if="column.key === 'delta'">
            <span :class="deltaClass(record.trend, record.delta)">{{ formatDelta(record.delta, record.metric) }}</span>
          </template>
        </template>
      </a-table>
      <div class="compare-foot">
        回退项 {{ compareResult.regressionCount || 0 }} 个；判定：<b>{{ compareResult.decision }}</b>
      </div>
    </div>

    <div class="card-surface quality-card">
      <EvalQualityPanel />
    </div>

    <div class="card-surface auto-run-card">
      <div class="auto-run-head">
        <span class="auto-run-title">发布自动回归</span>
        <span class="auto-run-desc">Agent / 工作流发布后自动触发，异步执行、失败不拦截发布</span>
        <a-button size="small" :loading="autoRunLoading" @click="loadAutoRuns">
          <ReloadOutlined /> 刷新
        </a-button>
      </div>
      <a-table v-if="autoRuns.length" :columns="autoRunColumns" :data-source="autoRuns" row-key="id" size="small" :pagination="false">
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'target'">
            {{ autoRunTypeLabel(record.triggerType) }} #{{ record.targetId }} <span class="muted">v{{ record.targetVersion ?? '-' }}</span>
          </template>
          <template v-if="column.key === 'decision'">
            <a-tag v-if="record.decision" :color="decisionColor(record.decision)">{{ record.decision }}</a-tag>
            <a-tag v-else color="default">{{ autoRunStatusLabel(record.status) }}</a-tag>
          </template>
          <template v-if="column.key === 'time'">{{ formatTime(record.createTime) }}</template>
        </template>
      </a-table>
      <div v-else class="auto-run-empty">暂无自动回归记录。发布 Agent 或工作流后将自动触发。</div>
    </div>

    <div class="card-surface runs-card">
      <a-table :columns="runColumns" :data-source="runs" row-key="id" :loading="loading" size="middle" :pagination="pagination" @change="onTableChange">
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'name'">
            <a @click="openDetail(record)">{{ record.name }}</a>
            <div class="row-desc">{{ record.description || record.releaseNote || '-' }}</div>
          </template>
          <template v-if="column.key === 'version'">
            <a-tag color="blue">Agent v{{ record.agentVersion || '-' }}</a-tag>
            <a-tag v-if="record.skillVersion" color="purple">Skill {{ record.skillVersion }}</a-tag>
          </template>
          <template v-if="column.key === 'status'">
            <a-tag :color="runStatusColor(record.status)">{{ runStatusLabel(record.status) }}</a-tag>
            <a-progress v-if="record.status === 'RUNNING'" :percent="record.progress || 0" :show-info="false" style="width: 70px; margin-top: 4px" />
          </template>
          <template v-if="column.key === 'gates'">
            <a-tag v-if="record.gatesPassed" color="green">PASS</a-tag>
            <a-tag v-else color="red">FAIL</a-tag>
          </template>
          <template v-if="column.key === 'metrics'">
            <div class="mini-metrics">
              <span>命中 <b>{{ fmtPct(record.summaryObj?.skill_hit_rate) }}</b></span>
              <span>成功 <b>{{ fmtPct(record.summaryObj?.task_success_rate) }}</b></span>
              <span>Judge <b>{{ fmtFixed(record.summaryObj?.judge_avg_score) }}</b></span>
            </div>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'action'">
            <div class="row-actions">
              <a @click="openDetail(record)">报告</a>
              <a @click="exportRun(record, 'md')">MD</a>
              <a @click="exportRun(record, 'json')">JSON</a>
            </div>
          </template>
        </template>
      </a-table>
    </div>

    <a-drawer v-model:open="detailVisible" :width="drawerWidth" placement="right" :mask-closable="false" class="eval-detail-drawer">
      <template #title>
        <div class="drawer-title">
          <span>评测报告 · {{ detailRun?.name || '' }}</span>
          <div class="drawer-title-actions">
            <a-button size="small" :loading="exporting" @click="exportRun(detailRun, 'md')">导出 Markdown</a-button>
            <a-button size="small" :loading="exporting" @click="exportRun(detailRun, 'json')">导出 JSON</a-button>
          </div>
        </div>
      </template>

      <div v-if="detailLoading" class="drawer-loading"><a-spin size="large" /></div>
      <template v-else-if="detailRun">
        <div class="report-meta">
          <a-descriptions :column="3" size="small" bordered>
            <a-descriptions-item label="运行 ID">{{ detailRun.id }}</a-descriptions-item>
            <a-descriptions-item label="类型">{{ detailRun.evalType === 'skill' ? 'Skill 维度' : 'Agent 维度' }}</a-descriptions-item>
            <a-descriptions-item label="状态">
              <a-tag :color="runStatusColor(detailRun.status)">{{ runStatusLabel(detailRun.status) }}</a-tag>
            </a-descriptions-item>
            <a-descriptions-item label="Agent 版本">v{{ detailRun.agentVersion || '-' }}</a-descriptions-item>
            <a-descriptions-item label="Skill 版本">{{ detailRun.skillVersion || '-' }}</a-descriptions-item>
            <a-descriptions-item label="数据集版本">{{ detailRun.datasetVersionId || '-' }}</a-descriptions-item>
            <a-descriptions-item label="用例数" :span="1">{{ detailRun.summaryObj?.case_count ?? '-' }}</a-descriptions-item>
            <a-descriptions-item label="trials">{{ detailRun.summaryObj?.trials ?? '-' }}</a-descriptions-item>
            <a-descriptions-item label="创建时间" :span="1">{{ formatTime(detailRun.createTime) }}</a-descriptions-item>
          </a-descriptions>
        </div>

        <div class="section-block">
          <div class="section-title">测评体系全流程</div>
          <EvalFlowDiagram />
        </div>

        <div class="section-block">
          <div class="section-title">核心指标</div>
          <div class="metric-grid">
            <div v-for="m in primaryMetrics" :key="m.key" class="metric-card">
              <span class="metric-card-label">{{ m.label }}</span>
              <span class="metric-card-value" :class="m.valueClass">{{ m.display }}</span>
              <span class="metric-card-key">{{ m.key }}</span>
            </div>
          </div>
        </div>

        <div class="section-block" v-if="layeredList.length">
          <div class="section-title">分层评估（数据飞轮阶段二）</div>
          <div class="layer-grid">
            <div v-for="layer in layeredList" :key="layer.key" class="layer-card">
              <div class="layer-card-head">
                <span class="layer-name">{{ layer.name }}</span>
                <span class="layer-score" :class="scoreClass(layer.score)">{{ layer.score == null ? '-' : fmtPct(layer.score) }}</span>
              </div>
              <a-progress :percent="layer.score == null ? 0 : Math.round(layer.score * 100)"
                          :show-info="false" :stroke-color="scoreStroke(layer.score)" size="small" />
              <div class="layer-items">
                <span v-for="(v, k) in layer.items" :key="k" class="layer-item">
                  {{ layerLabel(k) }}={{ formatLayerValue(k, v) }}
                </span>
              </div>
            </div>
          </div>
        </div>

        <div class="section-block">
          <div class="section-title">上线门禁</div>
          <div class="gate-summary">
            <a-tag :color="detailReport?.decision === 'PASS' ? 'green' : detailReport?.decision === 'REVIEW' ? 'orange' : 'red'">
              {{ detailReport?.decision || (detailRun.gatesPassed ? 'PASS' : 'FAIL') }}
            </a-tag>
            <span class="gate-note">共 {{ (detailReport?.gates || []).length }} 项，通过 {{ (detailReport?.gates || []).filter(g => g.passed).length }} 项</span>
          </div>
          <a-table :columns="gateColumns" :data-source="detailReport?.gates || []" row-key="metric" size="small" :pagination="false">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'metric'">{{ metricLabel(record.metric) }}</template>
              <template v-if="column.key === 'passed'">
                <a-tag :color="record.passed ? 'green' : 'red'">{{ record.passed ? '通过' : '未通过' }}</a-tag>
              </template>
            </template>
          </a-table>
        </div>

        <div class="section-block">
          <div class="section-title">报告正文</div>
          <div class="report-actions">
            <a-button size="small" @click="reportView = 'structured'">结构化</a-button>
            <a-button size="small" @click="reportView = 'markdown'">Markdown</a-button>
            <a-button size="small" @click="exportRun(detailRun, 'md')">下载报告</a-button>
          </div>
          <div v-if="reportView === 'structured'" class="report-json-wrap">
            <pre class="report-pre">{{ JSON.stringify(detailReport || {}, null, 2) }}</pre>
          </div>
          <div v-else class="report-json-wrap">
            <pre class="report-pre">{{ markdownReport }}</pre>
          </div>
        </div>

        <div class="section-block">
          <div class="section-title">逐条用例（{{ detailCases.length }}）</div>
          <a-table :columns="caseColumns" :data-source="detailCases" row-key="id" size="small" :pagination="false" :expanded-row-keys="expandedCaseKeys" @expanded-rows-change="onCaseExpand">
            <template #expandIcon="{ expanded, record, onExpand }">
              <span class="case-expand" @click="onExpand(record, $event)">{{ expanded ? '−' : '+' }}</span>
            </template>
            <template #expandedRowRender="{ record }">
              <div class="case-detail">
                <div><b>输入：</b>{{ record.input }}</div>
                <div><b>期望输出：</b>{{ record.expectedOutput || '-' }}</div>
                <div><b>实际输出：</b>{{ record.actualOutput || '-' }}</div>
                <div><b>期望 Skill：</b>{{ record.expectedSkill || '-' }} / <b>实际命中：</b>{{ record.actualSkills || '-' }}</div>
                <div><b>工具轨迹：</b>{{ prettyJson(record.trajectory) }}</div>
                <div v-if="record.errorMessage" class="case-error"><b>错误：</b>{{ record.errorMessage }}</div>
              </div>
            </template>
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'input'">
                <span class="case-input">{{ truncate(record.input, 42) }}</span>
              </template>
              <template v-if="column.key === 'skill'">
                <a-tag v-if="record.skillHit" color="green">命中</a-tag>
                <a-tag v-else color="red">未命中</a-tag>
                <span class="case-skill-name">{{ record.actualSkills || '-' }}</span>
              </template>
              <template v-if="column.key === 'success'">
                <a-tag :color="record.success ? 'green' : 'red'">{{ record.success ? '成功' : '失败' }}</a-tag>
              </template>
              <template v-if="column.key === 'judge'">
                {{ record.judgeScore != null ? Number(record.judgeScore).toFixed(2) : '-' }}
              </template>
              <template v-if="column.key === 'latency'">
                {{ record.latencyMs ?? '-' }} ms
              </template>
            </template>
          </a-table>
        </div>

        <div v-if="detailReport?.badCases?.length" class="section-block">
          <div class="section-title">BadCase（{{ detailReport.badCases.length }}）</div>
          <div v-for="(bc, i) in detailReport.badCases" :key="i" class="badcase-item">
            <div class="badcase-input">{{ bc.input }}</div>
            <div class="badcase-meta">
              <span>命中：{{ bc.skillHit ? '是' : '否' }}</span>
              <span>Judge：{{ bc.judgeScore }}</span>
              <span>工具：{{ Array.isArray(bc.tools) ? bc.tools.join(', ') : bc.tools }}</span>
            </div>
          </div>
        </div>
      </template>
    </a-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { BarChartOutlined, ReloadOutlined } from '@ant-design/icons-vue'
import { message } from 'ant-design-vue'
import {
  getAgentEvalRuns, getAgentEvalRun, getAgentEvalCases, getAgentEvalReport,
  compareAgentEvalRuns, downloadAgentEvalReport,
} from '../api/evalAgent'
import { formatTime } from '../utils/format'
import { getLatestAutoRuns } from '../api/evalAutoRun'
import EvalFlowDiagram from '../components/eval/EvalFlowDiagram.vue'
import EvalQualityPanel from '../components/eval/EvalQualityPanel.vue'

const loading = ref(false)
const runs = ref([])
const pagination = reactive({ current: 1, pageSize: 20, total: 0, showSizeChanger: true, showTotal: t => `共 ${t} 条` })

const detailVisible = ref(false)
const detailLoading = ref(false)
const detailRun = ref(null)
const detailCases = ref([])
const detailReport = ref(null)
const reportView = ref('structured')
const expandedCaseKeys = ref([])
const exporting = ref(false)
// 报告抽屉按视口 80vw 展示，容纳完整流程图与报告内容
const drawerWidth = '80vw'

const compareBase = ref(null)
const compareTarget = ref(null)
const compareLoading = ref(false)
const compareResult = ref(null)

const autoRuns = ref([])
const autoRunLoading = ref(false)
const autoRunColumns = [
  { title: '触发目标', key: 'target', width: 200 },
  { title: '门禁判定', key: 'decision', width: 120 },
  { title: '触发时间', key: 'time', width: 180 },
]
function autoRunTypeLabel(t) { return { agent: 'Agent', workflow: '工作流', skill: 'Skill', prompt: 'Prompt' }[t] || t || '-' }
function autoRunStatusLabel(s) { return { pending: '等待执行', running: '执行中', completed: '已完成', failed: '失败' }[s] || s || '-' }
async function loadAutoRuns() {
  autoRunLoading.value = true
  try {
    const res = await getLatestAutoRuns(10)
    autoRuns.value = res.data || []
  } catch (e) {
    autoRuns.value = []
  } finally {
    autoRunLoading.value = false
  }
}

const runOptions = computed(() => runs.value.map(r => ({ value: r.id, label: `${r.name} (${r.id})` })))

const runColumns = [
  { title: '运行名称', key: 'name', width: 230 },
  { title: '版本', key: 'version', width: 180 },
  { title: '状态', key: 'status', width: 120 },
  { title: '门禁', key: 'gates', width: 90, align: 'center' },
  { title: '核心指标', key: 'metrics', width: 230 },
  { title: '创建时间', key: 'createTime', width: 170 },
  { title: '操作', key: 'action', width: 150 },
]

const gateColumns = [
  { title: '指标', key: 'metric', width: 200 },
  { title: '实际值', dataIndex: 'actual', key: 'actual', width: 110 },
  { title: '阈值', dataIndex: 'threshold', key: 'threshold', width: 110 },
  { title: '结果', key: 'passed', width: 100 },
]

const caseColumns = [
  { title: '用户输入', key: 'input', width: 260 },
  { title: 'Skill', key: 'skill', width: 190 },
  { title: '成功', key: 'success', width: 80, align: 'center' },
  { title: 'Judge', key: 'judge', width: 80, align: 'center' },
  { title: '耗时', key: 'latency', width: 100, align: 'right' },
]

const diffColumns = [
  { title: '指标', key: 'metric', width: 220 },
  { title: '基线', dataIndex: 'before', key: 'before', width: 130 },
  { title: '当前', dataIndex: 'after', key: 'after', width: 130 },
  { title: '变化', key: 'delta', width: 130 },
  { title: '趋势', key: 'trend', width: 110 },
]

const primaryMetrics = computed(() => {
  const s = detailRun.value?.summaryObj || {}
  const defs = [
    { key: 'skill_hit_rate', label: 'Skill 命中率', rate: true },
    { key: 'task_success_rate', label: '任务成功率', rate: true },
    { key: 'tool_selection_accuracy', label: '工具选择准确率', rate: true },
    { key: 'judge_avg_score', label: 'Judge 均分', rate: true },
    { key: 'pass_at_k', label: 'pass@k', rate: true },
    { key: 'avg_latency_ms', label: '平均延迟', suffix: 'ms' },
    { key: 'p95_latency_ms', label: 'P95 延迟', suffix: 'ms' },
    { key: 'avg_total_tokens', label: '平均 Token', suffix: '' },
    { key: 'avg_steps', label: '平均步数', suffix: '' },
  ]
  return defs.map(d => {
    const v = s[d.key]
    return {
      ...d,
      display: v == null ? '-' : d.rate ? fmtPct(v) : (typeof v === 'number' ? (Number.isInteger(v) ? v : v.toFixed(2)) : v) + (d.suffix ? ' ' + d.suffix : ''),
      valueClass: d.rate && v != null ? (v >= 0.8 ? 'good' : v >= 0.6 ? 'warn' : 'bad') : '',
    }
  })
})

const layeredList = computed(() => {
  const lm = detailReport.value?.layered_metrics || {}
  const names = { outcome: '结果层', process: '过程层', efficiency: '效率层', risk: '风险层', cost: '成本层' }
  return Object.keys(names).map(key => ({ key, name: names[key], ...(lm[key] || {}) }))
})

const markdownReport = computed(() => {
  const r = detailReport.value
  if (!r) return ''
  const lines = [`# ${r.name || 'Agent/Skill 上线报告'}`, '', `- 报告类型：${r.reportType || 'AGENT_SKILL_LAUNCH_REPORT'}`, `- 生成时间：${r.generatedAt || '-'}`, `- 判定：${r.decision || '-'}`]
  lines.push('', '## 测评体系全流程')
  lines.push('1. 用例集建设：能力集 / 回归集 / 红线集 → 版本快照锁定')
  lines.push('2. 版本化运行：Agent v · Skill v · 数据集 v → 双轮执行（意图命中 → read_skill 激活 → 依赖工具执行）→ trials(pass@k)')
  lines.push('3. 轨迹采集：一条长对话=Thread，每次提问=Trace，每个节点步骤=Span')
  lines.push('4. 四层指标：结果(命中/成功/pass@k)、过程(工具准确率/步数)、效率(延迟/Token)、风险(红线/Judge)')
  lines.push('5. 门禁与对比：阈值校验 PASS/FAIL → v1↔v2 回退检测 → 灰度 REVIEW')
  lines.push('6. 报告与闭环：MD/JSON 报告 → 可观测异常入 BadCase → 人工裁决沉淀黄金集 → 回流回归集')
  lines.push('', '## 版本信息')
  for (const [k, v] of Object.entries(r.version || {})) lines.push(`- ${k}: ${v}`)
  lines.push('', '## 核心指标')
  for (const [k, v] of Object.entries(r.summary || {})) lines.push(`- ${k}: ${v}`)
  lines.push('', '## 门禁')
  for (const g of r.gates || []) lines.push(`- ${g.metric}: ${g.actual} / ${g.threshold} → ${g.passed ? 'PASS' : 'FAIL'}`)
  if (r.badCases?.length) {
    lines.push('', '## BadCase')
    r.badCases.forEach((b, i) => lines.push(`${i + 1}. ${b.input}（命中=${b.skillHit}, judge=${b.judgeScore}）`))
  }
  return lines.join('\n')
})

onMounted(() => { loadRuns(); loadAutoRuns() })

async function loadRuns() {
  loading.value = true
  try {
    const res = await getAgentEvalRuns({ pageNum: pagination.current, pageSize: pagination.pageSize })
    const records = res.data?.records || []
    runs.value = records.map(r => ({
      ...r,
      summaryObj: parseObj(r.summary),
      gatesPassed: !!parseObj(r.summary)?.gates_passed,
    }))
    pagination.total = res.data?.total || 0
  } catch (e) {
    message.error('加载评测运行失败：' + (e.message || '未知错误'))
  } finally {
    loading.value = false
  }
}

function onTableChange(pag) {
  pagination.current = pag.current
  pagination.pageSize = pag.pageSize
  loadRuns()
}

async function openDetail(run) {
  detailRun.value = null
  detailCases.value = []
  detailReport.value = null
  expandedCaseKeys.value = []
  reportView.value = 'structured'
  detailVisible.value = true
  detailLoading.value = true
  try {
    const [detail, cases, report] = await Promise.all([
      getAgentEvalRun(run.id), getAgentEvalCases(run.id), getAgentEvalReport(run.id),
    ])
    detailRun.value = { ...(detail.data || {}), summaryObj: parseObj(detail.data?.summary) }
    detailCases.value = (cases.data || []).map(c => ({
      ...c,
      trajectoryArr: parseArr(c.trajectory),
    }))
    detailReport.value = report.data || null
  } catch (e) {
    message.error('加载报告失败：' + (e.message || '未知错误'))
  } finally {
    detailLoading.value = false
  }
}

async function exportRun(run, format) {
  if (!run?.id) return
  exporting.value = true
  try {
    await downloadAgentEvalReport(run.id, format)
    message.success(`已导出 ${format.toUpperCase()} 报告`)
  } catch (e) {
    message.error('导出失败：' + (e.message || '未知错误'))
  } finally {
    exporting.value = false
  }
}

async function handleCompare() {
  compareLoading.value = true
  try {
    const res = await compareAgentEvalRuns(compareBase.value, compareTarget.value)
    compareResult.value = res.data || null
  } catch (e) {
    message.error('指标对比失败：' + (e.message || '未知错误'))
  } finally {
    compareLoading.value = false
  }
}

function parseObj(v) {
  if (!v) return {}
  if (typeof v === 'object') return v
  try { return JSON.parse(v) } catch { return {} }
}
function parseArr(v) {
  if (!v) return []
  if (Array.isArray(v)) return v
  try { return JSON.parse(v) } catch { return [] }
}
function prettyJson(v) {
  const arr = parseArr(v)
  return arr.length ? arr.map(x => `[${x.tool || x.name || 'step'}] ${x.args || ''} → ${(x.result || x.output || '').toString().slice(0, 80)}`).join(' → ') : (v || '-')
}
function fmtPct(v) {
  return v == null ? '-' : (Number(v) * 100).toFixed(1) + '%'
}
function fmtFixed(v) {
  return v == null ? '-' : Number(v).toFixed(2)
}
function formatDelta(delta, metric) {
  if (delta == null) return '-'
  if (/ms$|tokens$|steps$|count$/.test(metric)) return (delta > 0 ? '+' : '') + Number(delta).toFixed(0)
  return (delta > 0 ? '+' : '') + Number(delta).toFixed(4)
}
function deltaClass(trend, delta) {
  if (trend === 'flat') return 'delta-flat'
  return trend === 'improved' ? 'delta-good' : 'delta-bad'
}
function trendLabel(t) {
  return { improved: '改善', regressed: '回退', flat: '持平' }[t] || t
}
function trendColor(t) {
  return { improved: 'green', regressed: 'red', flat: 'default' }[t] || 'default'
}
function decisionColor(d) {
  return d === 'PASS' ? 'green' : d === 'REVIEW' ? 'orange' : 'red'
}
function runStatusColor(s) {
  return { COMPLETED: 'green', RUNNING: 'blue', FAILED: 'red', STOPPED: 'default' }[s] || 'default'
}
function runStatusLabel(s) {
  return { COMPLETED: '已完成', RUNNING: '运行中', FAILED: '失败', STOPPED: '已停止' }[s] || s
}
const metricLabelMap = {
  skill_hit_rate: 'Skill 命中率', task_success_rate: '任务成功率', intent_hit_rate: '意图命中率',
  tool_selection_accuracy: '工具选择准确率', judge_avg_score: 'Judge 均分', pass_at_k: 'pass@k',
  avg_latency_ms: '平均延迟', p95_latency_ms: 'P95 延迟', avg_total_tokens: '平均 Token',
  avg_steps: '平均步数', case_count: '用例数', trials: '试验次数',
}
function metricLabel(k) { return metricLabelMap[k] || k }
function truncate(s, n) {
  const str = String(s ?? '')
  return str.length > n ? str.slice(0, n) + '…' : str
}
function onCaseExpand(keys) { expandedCaseKeys.value = keys }

const layerLabelMap = {
  task_success_rate: '任务成功', pass_at_k: 'pass@k', intent_hit_rate: '意图命中',
  skill_hit_rate: 'Skill命中', tool_selection_accuracy: '工具准确', avg_steps: '平均步数',
  avg_latency_ms: '平均延迟', p95_latency_ms: 'P95延迟', judge_avg_score: 'Judge分',
  judge_agreement_rate: '复核一致率', judge_avg_score_delta: '分差', reviewed_count: '已复核',
  avg_total_tokens: '平均Token', avg_cost_yuan: '平均成本',
}
function layerLabel(k) { return layerLabelMap[k] || k }
function formatLayerValue(k, v) {
  if (k === 'avg_cost_yuan') return '¥' + Number(v).toFixed(4)
  if (typeof v === 'number' && (k.endsWith('_rate') || k === 'judge_avg_score' || k === 'pass_at_k')) return (v * 100).toFixed(1) + '%'
  return v
}
function scoreClass(s) { s = Number(s); return s >= 0.8 ? 'good' : s >= 0.6 ? 'warn' : 'bad' }
function scoreStroke(s) { s = Number(s); return s >= 0.8 ? '#52c41a' : s >= 0.6 ? '#faad14' : '#ff4d4f' }
</script>

<style scoped>
.agent-eval-page { padding: 20px 24px; }
.page-head { display: flex; justify-content: space-between; align-items: flex-start; flex-wrap: wrap; gap: 12px; margin-bottom: 16px; }
.page-title { font-size: 20px; font-weight: 600; margin: 0 0 4px; color: var(--color-text-primary); }
.page-sub { font-size: 12px; color: var(--color-text-secondary); margin: 0; }
.head-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.compare-arrow { color: var(--color-text-secondary); }
.card-surface { background: var(--color-bg-container); border: 1px solid var(--color-border); border-radius: 10px; }
.runs-card { padding: 8px 12px; }
.compare-panel { padding: 14px 16px; margin-bottom: 14px; }
.auto-run-card { padding: 14px 16px; margin-bottom: 14px; }
.quality-card { padding: 14px 16px; margin-bottom: 14px; }
.auto-run-head { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; }
.auto-run-title { font-size: 14px; font-weight: 500; }
.auto-run-desc { font-size: 12px; color: var(--color-text-secondary); flex: 1; }
.auto-run-empty { font-size: 12px; color: var(--color-text-secondary); padding: 8px 0; }
.muted { color: var(--color-text-secondary); }
.compare-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; }
.compare-title { font-weight: 600; margin-right: 12px; }
.compare-desc { font-size: 12px; color: var(--color-text-secondary); }
.compare-foot { margin-top: 10px; font-size: 12px; color: var(--color-text-secondary); }
.row-desc { font-size: 11px; color: var(--color-text-secondary); margin-top: 2px; }
.mini-metrics { display: flex; flex-direction: column; gap: 2px; font-size: 12px; color: var(--color-text-secondary); }
.mini-metrics b { color: var(--color-text-primary); }
.row-actions { display: flex; gap: 10px; }
.drawer-title { display: flex; justify-content: space-between; align-items: center; width: 100%; padding-right: 16px; }
.drawer-title-actions { display: flex; gap: 8px; }
.drawer-loading { display: flex; justify-content: center; padding: 80px 0; }
.report-meta { margin-bottom: 18px; }
.section-block { margin-bottom: 22px; }
.section-title { font-weight: 600; font-size: 14px; margin-bottom: 10px; padding-left: 8px; border-left: 3px solid var(--color-primary); }
.metric-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 10px; }
.metric-card { border: 1px solid var(--color-border); border-radius: 8px; padding: 10px 12px; display: flex; flex-direction: column; gap: 4px; }
.metric-card-label { font-size: 12px; color: var(--color-text-secondary); }
.metric-card-value { font-size: 20px; font-weight: 600; }
.metric-card-value.good { color: var(--color-success); }
.metric-card-value.warn { color: var(--color-warning); }
.metric-card-value.bad { color: var(--color-error); }
.metric-card-key { font-size: 10px; color: var(--color-text-tertiary); }
.gate-summary { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; }
.gate-note { font-size: 12px; color: var(--color-text-secondary); }
.report-actions { display: flex; gap: 8px; margin-bottom: 8px; }
.report-json-wrap { max-height: 380px; overflow: auto; background: var(--color-bg-layout); border-radius: 8px; border: 1px solid var(--color-border); }
.report-pre { margin: 0; padding: 12px; font-size: 12px; line-height: 1.6; white-space: pre-wrap; word-break: break-all; }
.case-expand { display: inline-block; width: 22px; text-align: center; cursor: pointer; color: var(--color-primary); font-weight: 600; }
.case-input { font-size: 12px; }
.case-skill-name { margin-left: 6px; font-size: 11px; color: var(--color-text-secondary); }
.case-detail { background: var(--color-bg-layout); border-radius: 6px; padding: 10px 14px; font-size: 12px; line-height: 1.8; }
.case-error { color: var(--color-error); }
.badcase-item { border: 1px solid var(--color-border); border-radius: 8px; padding: 10px 12px; margin-bottom: 8px; }
.badcase-input { font-size: 13px; margin-bottom: 4px; }
.badcase-meta { display: flex; gap: 16px; font-size: 11px; color: var(--color-text-secondary); }
.metric-name { display: block; }
.metric-key { display: block; font-size: 10px; color: var(--color-text-secondary); }
.delta-good { color: var(--color-success); }
.delta-bad { color: var(--color-error); }
.delta-flat { color: var(--color-text-secondary); }
.layer-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 12px; }
.layer-card { border: 1px solid var(--color-border); border-radius: 8px; padding: 12px 14px; }
.layer-card-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.layer-name { font-weight: 600; font-size: 13px; }
.layer-score { font-size: 18px; font-weight: 600; }
.layer-score.good { color: var(--color-success); }
.layer-score.warn { color: var(--color-warning); }
.layer-score.bad { color: var(--color-error); }
.layer-items { display: flex; flex-wrap: wrap; gap: 6px 10px; margin-top: 8px; }
.layer-item { font-size: 11px; color: var(--color-text-secondary); }
</style>
