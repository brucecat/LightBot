<template>
  <div class="eval-quality">
    <div class="eq-head">
      <div>
        <div class="eq-title">评估质量治理 <span class="eq-phase">阶段二</span></div>
        <div class="eq-sub">Judge 抽样人工复核 · 一致性指标 · 黄金集分层与去重</div>
      </div>
      <a-button size="small" :loading="loading" @click="loadAll"><ReloadOutlined /> 刷新</a-button>
    </div>

    <a-tabs v-model:activeKey="tab" size="small">
      <!-- ============ Judge 人工复核 ============ -->
      <a-tab-pane key="judge" tab="Judge 人工复核">
        <div class="eq-toolbar">
          <a-select v-model:value="runId" placeholder="选择评测运行" style="width: 300px"
                    :options="runOptions" show-search option-filter-prop="label" />
          <a-input-number v-model:value="sampleLimit" :min="1" :max="100" style="width: 110px" addon-before="抽样" />
          <a-button type="primary" size="small" :disabled="!runId" :loading="sampling" @click="doSample">
            <ExperimentOutlined /> 抽样入队
          </a-button>
        </div>

        <div v-if="agreement" class="eq-agreement">
          <div class="eq-ag-item"><span>一致性</span><b :class="agreementColor(agreement.agreement_rate)">{{ fmtPct(agreement.agreement_rate) }}</b></div>
          <div class="eq-ag-item"><span>平均分差</span><b>{{ fmtFixed(agreement.avg_score_delta) }}</b></div>
          <div class="eq-ag-item"><span>已复核</span><b>{{ agreement.reviewed_count }}</b></div>
          <div class="eq-ag-item"><span>待复核</span><b>{{ agreement.pending_count }}</b></div>
        </div>

        <a-table v-if="reviews.length" :columns="reviewColumns" :data-source="reviews" row-key="id" size="small" :pagination="false">
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'case'">Case #{{ record.caseResultId }}</template>
            <template v-if="column.key === 'judge'">{{ fmtFixed(record.judgeScore) }}</template>
            <template v-if="column.key === 'status'">
              <a-tag :color="record.status === 'REVIEWED' ? 'green' : 'blue'">
                {{ record.status === 'REVIEWED' ? '已复核' : '待复核' }}
              </a-tag>
            </template>
            <template v-if="column.key === 'action'">
              <a v-if="record.status !== 'REVIEWED'" @click="openReview(record)">裁决</a>
              <span v-else class="muted">{{ verdictLabel(record.verdict) }}</span>
            </template>
          </template>
        </a-table>
        <a-empty v-else description="选择运行后点「抽样入队」生成复核队列" />

        <a-modal v-model:open="reviewOpen" title="Judge 人工裁决" @ok="doSubmit" :confirm-loading="submitting">
          <div v-if="activeReview" class="eq-review-form">
            <div class="eq-review-line">Case #{{ activeReview.caseResultId }} · 裁判分 <b>{{ fmtFixed(activeReview.judgeScore) }}</b></div>
            <div class="eq-field">
              <label>裁决</label>
              <a-select v-model:value="reviewForm.verdict" style="width: 100%"
                        :options="[{value:'CONFIRM',label:'CONFIRM · 认可裁判分'},{value:'CORRECT',label:'CORRECT · 修正分数'},{value:'OVERRIDE',label:'OVERRIDE · 推翻'}]" />
            </div>
            <div class="eq-field" v-if="reviewForm.verdict === 'CORRECT'">
              <label>人工分 (0-1)</label>
              <a-input-number v-model:value="reviewForm.humanScore" :min="0" :max="1" :step="0.05" style="width: 100%" />
            </div>
            <div class="eq-field">
              <label>备注</label>
              <a-textarea v-model:value="reviewForm.note" :rows="3" placeholder="复核理由（可选）" />
            </div>
          </div>
        </a-modal>
      </a-tab-pane>

      <!-- ============ 黄金集治理 ============ -->
      <a-tab-pane key="dataset" tab="黄金集质量治理">
        <div class="eq-toolbar">
          <a-select v-model:value="datasetId" placeholder="选择黄金集" style="width: 300px"
                    :options="datasetOptions" show-search option-filter-prop="label" />
          <a-button size="small" :disabled="!datasetId" :loading="covLoading" @click="loadCoverage">
            <BarChartOutlined /> 覆盖度
          </a-button>
        </div>

        <div v-if="coverage" class="eq-coverage">
          <div class="eq-cov-head">共 {{ coverage.total }} 条 · 有效 {{ coverage.active }} 条 · 重复组 {{ coverage.duplicateGroups }}</div>
          <div class="eq-cov-cols">
            <div>
              <div class="eq-cov-label">难度分布</div>
              <a-tag v-for="(n, k) in coverage.byDifficulty || {}" :key="k" color="blue">{{ k }}: {{ n }}</a-tag>
            </div>
            <div>
              <div class="eq-cov-label">质量层分布</div>
              <a-tag v-for="(n, k) in coverage.byTier || {}" :key="k" :color="tierColor(k)">{{ k }}: {{ n }}</a-tag>
            </div>
          </div>
        </div>

        <div v-if="duplicates.length" class="eq-dups">
          <div class="eq-cov-label">重复条目（{{ duplicates.length }} 组）</div>
          <div v-for="(d, i) in duplicates" :key="i" class="eq-dup-row">
            指纹 <code>{{ String(d.fingerprint).slice(0, 12) }}…</code> · {{ d.count }} 条 · ids: {{ (d.itemIds || []).join(', ') }}
          </div>
        </div>
        <div class="eq-tip">标注入口：在评测用例详情中对 BadCase 转入黄金集后，可对条目做难度/质量层/标签标注。</div>
      </a-tab-pane>
    </a-tabs>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { message } from 'ant-design-vue'
import { ReloadOutlined, ExperimentOutlined, BarChartOutlined } from '@ant-design/icons-vue'
import {
  sampleJudgeReviews, submitJudgeReview, getJudgeAgreement,
  getDatasetCoverage, getDatasetDuplicates,
} from '../../api/evalQuality'
import { getAgentEvalRuns } from '../../api/evalAgent'

const tab = ref('judge')
const loading = ref(false)
const runs = ref([])
const runId = ref(null)
const sampleLimit = ref(10)
const sampling = ref(false)
const reviews = ref([])
const agreement = ref(null)

const datasetId = ref(null)
const covLoading = ref(false)
const coverage = ref(null)
const duplicates = ref([])

const runOptions = computed(() => runs.value.map(r => ({ value: r.id, label: `${r.name} (${r.id})` })))
// 数据集选项：优先从运行记录里去重收集 datasetId
const datasetOptions = computed(() => {
  const ids = new Set(runs.value.map(r => r.datasetId).filter(Boolean))
  return [...ids].map(id => ({ value: id, label: `数据集 #${id}` }))
})

const reviewColumns = [
  { title: '用例', key: 'case', width: 130 },
  { title: '裁判分', key: 'judge', width: 100 },
  { title: '状态', key: 'status', width: 110 },
  { title: '操作', key: 'action', width: 120 },
]

const reviewOpen = ref(false)
const submitting = ref(false)
const activeReview = ref(null)
const reviewForm = ref({ verdict: 'CONFIRM', humanScore: 0.8, note: '' })

onMounted(loadAll)

async function loadAll() {
  loading.value = true
  try {
    const res = await getAgentEvalRuns({ pageNum: 1, pageSize: 200 })
    runs.value = res.data?.records || []
  } catch (e) {
    runs.value = []
  } finally {
    loading.value = false
  }
}

async function doSample() {
  if (!runId.value) return
  sampling.value = true
  try {
    const res = await sampleJudgeReviews(runId.value, sampleLimit.value)
    reviews.value = res.data || []
    await loadAgreement()
    message.success(`已抽样入队，队列 ${reviews.value.length} 条`)
  } catch (e) {
    message.error('抽样失败：' + (e.message || '未知错误'))
  } finally {
    sampling.value = false
  }
}

async function loadAgreement() {
  if (!runId.value) return
  try {
    const res = await getJudgeAgreement(runId.value)
    agreement.value = res.data || null
  } catch (e) {
    agreement.value = null
  }
}

function openReview(record) {
  activeReview.value = record
  reviewForm.value = { verdict: 'CONFIRM', humanScore: record.judgeScore != null ? Number(record.judgeScore) : 0.8, note: '' }
  reviewOpen.value = true
}

async function doSubmit() {
  if (!activeReview.value) return
  if (reviewForm.value.verdict === 'CORRECT' && reviewForm.value.humanScore == null) {
    message.warning('CORRECT 需填写人工分')
    return
  }
  submitting.value = true
  try {
    const payload = { verdict: reviewForm.value.verdict, note: reviewForm.value.note }
    if (reviewForm.value.verdict === 'CORRECT') payload.humanScore = reviewForm.value.humanScore
    await submitJudgeReview(activeReview.value.id, payload)
    message.success('复核已提交')
    reviewOpen.value = false
    await doSample()
  } catch (e) {
    message.error('提交失败：' + (e.message || '未知错误'))
  } finally {
    submitting.value = false
  }
}

async function loadCoverage() {
  if (!datasetId.value) return
  covLoading.value = true
  try {
    const [cov, dup] = await Promise.all([
      getDatasetCoverage(datasetId.value), getDatasetDuplicates(datasetId.value),
    ])
    coverage.value = cov.data || null
    duplicates.value = dup.data || []
  } catch (e) {
    message.error('加载覆盖度失败：' + (e.message || '未知错误'))
  } finally {
    covLoading.value = false
  }
}

function fmtPct(v) { return v == null ? '-' : (Number(v) * 100).toFixed(1) + '%' }
function fmtFixed(v) { return v == null ? '-' : Number(v).toFixed(2) }
function agreementColor(v) { v = Number(v); return v >= 0.9 ? 'good' : v >= 0.7 ? 'warn' : 'bad' }
function verdictLabel(v) { return { CONFIRM: '认可', CORRECT: '修正', OVERRIDE: '推翻' }[v] || v }
function tierColor(t) { return { CORE: 'red', REGRESSION: 'blue', REDLINE: 'orange' }[t] || 'default' }
</script>

<style scoped>
.eval-quality { padding: 4px 2px; }
.eq-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 12px; }
.eq-title { font-size: 15px; font-weight: 600; }
.eq-phase { font-size: 11px; color: var(--color-primary); margin-left: 6px; font-weight: 400; }
.eq-sub { font-size: 12px; color: var(--color-text-secondary); margin-top: 2px; }
.eq-toolbar { display: flex; gap: 10px; align-items: center; margin-bottom: 12px; flex-wrap: wrap; }
.eq-agreement { display: flex; gap: 24px; background: var(--color-bg-layout); border-radius: 8px; padding: 10px 16px; margin-bottom: 12px; }
.eq-ag-item { display: flex; flex-direction: column; gap: 2px; font-size: 12px; }
.eq-ag-item span { color: var(--color-text-secondary); }
.eq-ag-item b { font-size: 16px; }
.eq-ag-item b.good { color: var(--color-success); }
.eq-ag-item b.warn { color: var(--color-warning); }
.eq-ag-item b.bad { color: var(--color-error); }
.eq-review-form .eq-review-line { margin-bottom: 12px; font-size: 13px; }
.eq-field { margin-bottom: 10px; }
.eq-field label { display: block; font-size: 12px; margin-bottom: 4px; color: var(--color-text-secondary); }
.eq-coverage { background: var(--color-bg-layout); border-radius: 8px; padding: 12px 16px; margin-bottom: 12px; }
.eq-cov-head { font-size: 13px; margin-bottom: 10px; }
.eq-cov-cols { display: flex; gap: 40px; flex-wrap: wrap; }
.eq-cov-label { font-size: 12px; color: var(--color-text-secondary); margin-bottom: 6px; }
.eq-cov-cols .ant-tag { margin-bottom: 4px; }
.eq-dups { background: var(--color-bg-layout); border-radius: 8px; padding: 10px 16px; margin-bottom: 12px; }
.eq-dup-row { font-size: 12px; padding: 3px 0; }
.eq-tip { font-size: 12px; color: var(--color-text-secondary); margin-top: 10px; }
.muted { color: var(--color-text-secondary); }
</style>
