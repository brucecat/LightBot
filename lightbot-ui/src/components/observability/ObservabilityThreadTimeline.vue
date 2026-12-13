<template>
  <div class="thread-timeline">
    <div class="thread-summary">
      <div class="sum-item"><span>会话 ID</span><b>{{ data.sessionId }}</b></div>
      <div class="sum-item"><span>提问次数</span><b>{{ data.traceCount }}</b></div>
      <div class="sum-item"><span>总费用 (¥)</span><b :title="costDetail(data.totalTokens)">{{ formatCost(data.totalTokens) }}</b></div>
      <div class="sum-item"><span>总耗时</span><b>{{ formatDuration(data.totalDurationMs) }}</b></div>
      <div class="sum-item"><span>Agent</span><b>{{ data.agentName || '-' }}</b></div>
      <div class="sum-item"><span>时间跨度</span><b>{{ formatTime(data.firstTime) }} ~ {{ formatTime(data.lastTime) }}</b></div>
    </div>

    <div class="timeline-toolbar">
      <span class="tl-title">时序图 · 每次提问为一条 trace，节点步骤为 span</span>
      <a-button size="small" @click="zoom = Math.max(0.5, zoom - 0.25)">缩小</a-button>
      <span class="zoom-label">{{ Math.round(zoom * 100) }}%</span>
      <a-button size="small" @click="zoom = Math.min(3, zoom + 0.25)">放大</a-button>
      <a-checkbox v-model:checked="showContext" style="margin-left: 12px">显示上下文快照</a-checkbox>
    </div>

    <div class="timeline-scroll">
      <div class="timeline-canvas" :style="{ minWidth: Math.round(760 * zoom) + 'px' }">
        <div class="axis-row">
          <div class="axis-label">时间轴</div>
          <div class="axis-track">
            <span v-for="p in [0, 25, 50, 75, 100]" :key="p" class="axis-tick" :style="{ left: p + '%' }">{{ p }}%</span>
          </div>
          <div class="axis-duration">耗时</div>
        </div>

        <template v-for="(trace, ti) in data.traces" :key="trace.id">
          <div class="trace-block">
            <div class="trace-head" @click="toggleTrace(ti)">
              <span class="trace-toggle">{{ expandedTraces.has(ti) ? '−' : '+' }}</span>
              <span class="trace-index">Trace {{ ti + 1 }}</span>
              <span class="trace-question">{{ truncate(trace.userQuestion || '(无用户提问)', 70) }}</span>
              <a-tag :color="trace.status === 'completed' ? 'green' : trace.status === 'failed' ? 'red' : 'blue'">
                {{ trace.status }}
              </a-tag>
              <span class="trace-meta">{{ formatTime(trace.createTime) }} · {{ formatDuration(trace.durationMs) }} · <span :title="costDetail(trace.totalTokens)">{{ formatCost(trace.totalTokens) }}</span></span>
            </div>

            <div v-if="expandedTraces.has(ti)" class="trace-body">
              <div
                v-for="(span, si) in trace.spans"
                :key="span.spanId + '-' + si"
                class="span-row"
                :class="{ active: selectedSpanKey === ti + '-' + si }"
                @click="selectSpan(ti, si)"
              >
                <div class="span-label" :style="{ paddingLeft: (spanDepth(span, trace.spans) * 14 + 6) + 'px' }">
                  <span class="span-depth-mark">{{ spanDepth(span, trace.spans) > 0 ? '└' : '' }}</span>
                  <span class="span-node-type" :class="'nt-' + (span.semantic?.nodeType || 'OTHER').toLowerCase()">
                    {{ span.semantic?.nodeType || span.name }}
                  </span>
                  <span class="span-name">{{ spanLabel(span) }}</span>
                </div>
                <div class="span-track">
                  <div
                    class="span-bar"
                    :class="[span.status === 'ERROR' ? 'bar-error' : 'bar-ok', 'bar-' + (span.semantic?.nodeType || 'other').toLowerCase()]"
                    :style="barStyle(span, trace)"
                  >
                    <span class="bar-text">{{ formatDuration(span.durationMs) }}</span>
                  </div>
                </div>
                <div class="span-duration">{{ formatDuration(span.durationMs) }}</div>
              </div>

              <div v-if="showContext && selectedTrace === ti" class="context-panel">
                <div class="ctx-title">当前上下文快照（messages_to_llm）</div>
                <pre class="ctx-pre">{{ contextSnapshot(trace) }}</pre>
              </div>
            </div>
          </div>
        </template>
      </div>
    </div>

    <div v-if="selectedSpan" class="span-detail-panel">
      <div class="sdp-head">
        <span class="sdp-title">{{ selectedSpan.semantic?.nodeType || selectedSpan.name }} · {{ spanLabel(selectedSpan) }}</span>
        <a-tag v-if="selectedSpan.status === 'ERROR'" color="red">ERROR</a-tag>
        <a-tag v-else color="green">OK</a-tag>
        <span class="sdp-meta">{{ formatDuration(selectedSpan.durationMs) }} · spanId={{ selectedSpan.spanId }}</span>
      </div>
      <div class="sdp-grid">
        <div class="sdp-item"><span>token 入/出</span><b>{{ selectedSpan.semantic?.tokenIn ?? '-' }} / {{ selectedSpan.semantic?.tokenOut ?? '-' }}</b></div>
        <div class="sdp-item"><span>finish reason</span><b>{{ selectedSpan.semantic?.finishReason || '-' }}</b></div>
        <div class="sdp-item"><span>retry count</span><b>{{ selectedSpan.semantic?.retryCount ?? 0 }}</b></div>
        <div class="sdp-item"><span>工具调用</span><b>{{ toolCallText(selectedSpan) }}</b></div>
      </div>
      <div class="sdp-section" v-if="inputText(selectedSpan)">
        <span class="sdp-section-title">输入 / 内容</span>
        <pre class="sdp-pre">{{ inputText(selectedSpan) }}</pre>
      </div>
      <div class="sdp-section" v-if="retrievedDocsText(selectedSpan)">
        <span class="sdp-section-title">检索文档</span>
        <pre class="sdp-pre">{{ retrievedDocsText(selectedSpan) }}</pre>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { formatTime } from '../../utils/format'
import { formatCost, costDetail } from '../../utils/cost'

const props = defineProps({ data: { type: Object, required: true } })

const expandedTraces = ref(new Set([0]))
const selectedSpanKey = ref(null)
const selectedTrace = ref(0)
const selectedSpan = ref(null)
const zoom = ref(1)
const showContext = ref(false)

onMounted(() => {
  if (props.data?.traces?.length) {
    const first = props.data.traces[0].spans?.find(s => s.name === 'llm_call')
      || props.data.traces[0].spans?.[0]
    if (first) selectSpan(0, props.data.traces[0].spans.indexOf(first))
  }
})

function toggleTrace(ti) {
  const next = new Set(expandedTraces.value)
  next.has(ti) ? next.delete(ti) : next.add(ti)
  expandedTraces.value = next
}

function selectSpan(ti, si) {
  const span = props.data.traces[ti]?.spans?.[si]
  if (!span) return
  selectedSpanKey.value = ti + '-' + si
  selectedTrace.value = ti
  selectedSpan.value = span
}

function spanDepth(span, spans) {
  const map = new Map(spans.map(s => [s.spanId, s]))
  let depth = 0
  let p = span.parentSpanId
  while (p && map.has(p) && depth < 10) {
    depth++
    p = map.get(p).parentSpanId
  }
  return depth
}

function spanLabel(span) {
  const name = span.name || ''
  const map = {
    session_resolve: '会话解析', agent_load: '加载 Agent', user_message: '用户提问',
    messages_to_llm: '组装模型上下文', llm_call: '模型调用', ai_reasoning: '思考/回复',
    tool_execute: '工具执行',
  }
  const base = map[name] || name
  if (name === 'tool_execute') return base + ' · ' + (span.attributes?.toolName || '')
  if (name === 'llm_call') return base + ' · ' + (span.attributes?.model || '')
  return base
}

function barStyle(span, trace) {
  const tStart = trace.startMs || 0
  const tEnd = trace.endMs || (tStart + 1)
  const total = Math.max(1, tEnd - tStart)
  const s = span.startTime || tStart
  const left = Math.max(0, ((s - tStart) / total) * 100)
  const width = Math.max(0.8, Math.min(100 - left, ((span.durationMs || 0) / total) * 100))
  return { left: left + '%', width: width + '%' }
}

function contextSnapshot(trace) {
  const span = trace.spans?.find(s => s.name === 'messages_to_llm')
  const messages = span?.semantic?.currentContext || span?.attributes?.messages
  if (!messages) return '（无上下文快照）'
  try {
    return typeof messages === 'string' ? messages : JSON.stringify(messages, null, 2)
  } catch { return String(messages) }
}

function inputText(span) {
  const a = span.attributes || {}
  if (span.name === 'user_message') return a.content || ''
  if (span.name === 'messages_to_llm') return `消息数：${a.messageCount ?? '-'}，工具数：${a.toolCount ?? '-'}（完整上下文见上方快照）`
  if (span.name === 'tool_execute') return `args：${formatJson(a.args)}`
  if (span.name === 'llm_call') return `replyPreview：${a.replyPreview || ''}`
  if (span.name === 'ai_reasoning') return a.content || ''
  return ''
}

function retrievedDocsText(span) {
  const docs = span.semantic?.retrievedDocs
  if (!docs) return ''
  try { return typeof docs === 'string' ? docs : JSON.stringify(docs, null, 2) } catch { return String(docs) }
}

function toolCallText(span) {
  const calls = span.semantic?.toolCalls || []
  if (!calls.length) return '-'
  return calls.map(c => c.toolName || 'tool').join(', ')
}

function formatJson(v) {
  if (v == null) return '-'
  try { return typeof v === 'string' ? v : JSON.stringify(v) } catch { return String(v) }
}

function formatNumber(v) {
  return v == null ? '-' : Number(v).toLocaleString('zh-CN')
}

function formatDuration(ms) {
  const n = Number(ms || 0)
  if (n < 1000) return n + 'ms'
  if (n < 60000) return (n / 1000).toFixed(2) + 's'
  return Math.floor(n / 60000) + 'm' + ((n % 60000) / 1000).toFixed(1) + 's'
}

function truncate(s, n) {
  const str = String(s ?? '')
  return str.length > n ? str.slice(0, n) + '…' : str
}
</script>

<style scoped>
.thread-timeline { font-size: 13px; color: var(--color-text-primary); }
.thread-summary { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 8px; margin-bottom: 14px; }
.sum-item { background: var(--color-bg-layout); border-radius: 8px; padding: 8px 10px; display: flex; flex-direction: column; gap: 3px; }
.sum-item span { font-size: 11px; color: var(--color-text-secondary); }
.sum-item b { font-size: 13px; }
.timeline-toolbar { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; }
.tl-title { font-weight: 600; margin-right: auto; }
.zoom-label { font-size: 12px; color: var(--color-text-secondary); width: 42px; text-align: center; }
.timeline-scroll { overflow-x: auto; border: 1px solid var(--color-border); border-radius: 8px; }
.timeline-canvas { padding: 10px 12px; }
.axis-row, .span-row { display: grid; grid-template-columns: 300px 1fr 90px; align-items: center; gap: 8px; }
.axis-row { margin-bottom: 8px; border-bottom: 1px solid var(--color-border); padding-bottom: 6px; }
.axis-label { font-size: 11px; color: var(--color-text-secondary); }
.axis-track { position: relative; height: 18px; }
.axis-tick { position: absolute; top: 0; font-size: 10px; color: var(--color-text-secondary); transform: translateX(-50%); }
.axis-duration { font-size: 11px; color: var(--color-text-secondary); text-align: right; }
.trace-block { margin-bottom: 10px; border: 1px solid var(--color-border); border-radius: 8px; overflow: hidden; }
.trace-head { display: flex; align-items: center; gap: 8px; padding: 8px 10px; background: var(--color-bg-layout); cursor: pointer; }
.trace-toggle { width: 16px; font-weight: 600; color: var(--color-primary); }
.trace-index { font-weight: 600; white-space: nowrap; }
.trace-question { flex: 1; min-width: 0; color: var(--color-text-secondary); font-size: 12px; }
.trace-meta { font-size: 11px; color: var(--color-text-secondary); white-space: nowrap; }
.trace-body { padding: 8px 10px; }
.span-row { min-height: 30px; padding: 3px 0; border-radius: 4px; cursor: pointer; }
.span-row:hover { background: var(--color-bg-layout); }
.span-row.active { background: var(--color-primary-bg, var(--color-bg-layout)); }
.span-label { display: flex; align-items: center; gap: 5px; min-width: 0; font-size: 12px; }
.span-depth-mark { color: var(--color-text-secondary); }
.span-node-type { font-size: 10px; padding: 1px 5px; border-radius: 3px; background: var(--color-bg-layout); color: var(--color-text-secondary); white-space: nowrap; }
.nt-llm { color: var(--color-primary); }
.nt-tool { color: var(--color-warning); }
.nt-context { color: var(--color-info); }
.span-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.span-track { position: relative; height: 16px; background: var(--color-bg-layout); border-radius: 4px; }
.span-bar { position: absolute; top: 0; height: 100%; border-radius: 3px; min-width: 3px; display: flex; align-items: center; padding: 0 3px; overflow: hidden; }
.bar-ok { background: var(--color-primary); opacity: 0.75; }
.bar-error { background: var(--color-error); opacity: 0.85; }
.bar-tool { background: var(--color-warning); }
.bar-context { background: var(--color-info); }
.bar-reasoning { background: var(--color-purple, var(--color-primary)); }
.bar-text { font-size: 10px; color: #fff; white-space: nowrap; }
.span-duration { text-align: right; font-size: 11px; color: var(--color-text-secondary); }
.context-panel { margin-top: 8px; border-top: 1px dashed var(--color-border); padding-top: 8px; }
.ctx-title, .sdp-section-title { font-size: 12px; font-weight: 600; margin-bottom: 5px; }
.ctx-pre, .sdp-pre { margin: 0; max-height: 220px; overflow: auto; background: var(--color-bg-layout); border-radius: 6px; padding: 8px; font-size: 11px; line-height: 1.6; white-space: pre-wrap; word-break: break-all; }
.span-detail-panel { margin-top: 14px; border: 1px solid var(--color-border); border-radius: 8px; padding: 12px; }
.sdp-head { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; }
.sdp-title { font-weight: 600; }
.sdp-meta { margin-left: auto; font-size: 11px; color: var(--color-text-secondary); }
.sdp-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 8px; margin-bottom: 10px; }
.sdp-item { display: flex; flex-direction: column; gap: 2px; }
.sdp-item span { font-size: 11px; color: var(--color-text-secondary); }
.sdp-item b { font-size: 12px; }
.sdp-section { margin-top: 8px; }
</style>
