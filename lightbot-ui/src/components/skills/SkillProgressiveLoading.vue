<template>
  <div class="skill-progressive">
    <div class="spl-intro">
      <div class="spl-intro-icon">⚡</div>
      <div>
        <div class="spl-intro-title">渐进式加载（Progressive Skill Loading）</div>
        <div class="spl-intro-desc">
          Skill 不在启动时全量注入模型上下文，而是按「摘要 → 激活 → 依赖 → 验证」四层逐级展开：
          先看目录（低成本），再按需读取全文，最后才加载依赖工具。这样可显著降低每轮 prompt 的 token 开销，
          同时让 Agent 只携带当前任务真正需要的指令与工具。
        </div>
      </div>
    </div>

    <div class="spl-pipeline">
      <div v-for="(level, i) in levels" :key="i" class="spl-level" :style="{ '--lv-color': level.color }">
        <div class="spl-level-badge">
          <span class="spl-lv-tag">L{{ i }}</span>
          <span class="spl-lv-name">{{ level.name }}</span>
        </div>
        <div class="spl-level-card">
          <div class="spl-lv-head">
            <span class="spl-lv-icon">{{ level.icon }}</span>
            <span class="spl-lv-title">{{ level.title }}</span>
            <a-tag :color="level.tagColor">{{ level.tag }}</a-tag>
          </div>
          <div class="spl-lv-desc">{{ level.desc }}</div>
          <div class="spl-lv-points">
            <div v-for="(p, pi) in level.points" :key="pi" class="spl-point">
              <span class="spl-point-mark">›</span><span>{{ p }}</span>
            </div>
          </div>
        </div>
        <div v-if="i < levels.length - 1" class="spl-connector"><span>▼</span><em>{{ level.next }}</em></div>
      </div>
    </div>

    <div class="spl-profile">
      <div class="spl-profile-title">当前 Skill 加载画像</div>
      <div class="spl-profile-grid">
        <div class="spl-pf-item"><span>命名空间 (slug)</span><b>{{ skill?.slug || '-' }}</b></div>
        <div class="spl-pf-item"><span>版本</span><b>v{{ skill?.version || '1.0.0' }}</b></div>
        <div class="spl-pf-item"><span>L0 摘要大小</span><b>{{ summarySize }} 字</b></div>
        <div class="spl-pf-item"><span>L1 全文大小</span><b>{{ templateSize }} 字</b></div>
        <div class="spl-pf-item"><span>L2 依赖工具</span><b>{{ depToolCount }} 个</b></div>
        <div class="spl-pf-item"><span>L2 依赖 MCP</span><b>{{ depMcpCount }} 个</b></div>
        <div class="spl-pf-item"><span>L2 依赖 Skill</span><b>{{ depSkillCount }} 个</b></div>
        <div class="spl-pf-item"><span>节省预估</span><b class="spl-save">{{ savingRatio }}</b></div>
      </div>
      <div class="spl-profile-note">
        摘要层仅暴露「名称 + 描述 + slug + 版本」，全文（promptTemplate）在模型调用 <code>read_skill</code> 后才进入上下文，
        依赖工具在激活后的「下一轮」才注入，避免首轮工具集膨胀。
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  skill: { type: Object, default: () => ({}) },
  depToolCount: { type: Number, default: 0 },
  depMcpCount: { type: Number, default: 0 },
  depSkillCount: { type: Number, default: 0 },
})

const levels = [
  {
    name: '摘要注入', color: '#1890ff', tagColor: 'blue', icon: '📇',
    title: 'L0 · Skill 目录（每轮必付）', tag: '低成本',
    desc: 'Agent 启动时只把所有绑定 Skill 的名称、描述、slug、版本作为摘要写入系统提示，模型据此判断是否需要启用。',
    points: [
      '不注入 promptTemplate 全文，避免上下文膨胀',
      '摘要按 sortOrder 排序，附带依赖工具名提示',
      '典型成本：每个 Skill 仅几十 token',
    ],
    next: '模型识别到相关意图',
  },
  {
    name: '按需激活', color: '#722ed1', tagColor: 'purple', icon: '🔑',
    title: 'L1 · read_skill 读取全文', tag: '按需',
    desc: '模型通过意图识别命中某 Skill 后，主动调用 read_skill 工具读取完整指令；激活状态写入 Redis，跨轮次持久化。',
    points: [
      '全文指令此刻才进入上下文并生效',
      '激活态按 sessionId 持久化，多轮对话不重复加载',
      '未命中的 Skill 全程只停留在 L0',
    ],
    next: '解析该 Skill 的依赖闭包',
  },
  {
    name: '依赖展开', color: '#fa8c16', tagColor: 'orange', icon: '🧩',
    title: 'L2 · 依赖工具 / MCP / 子 Skill', tag: '下一轮',
    desc: 'Skill 激活后，DFS 展开其依赖闭包（含依赖的 Skill），把这些工具与 MCP Server 在下一轮合并进可调用工具集。',
    points: [
      '工具、MCP、子 Skill 三类依赖统一展开',
      'DFS 拓扑展开并做循环检测，避免死循环',
      '同名工具去重，只注册一次',
    ],
    next: '执行完整工作流',
  },
  {
    name: '效果验证', color: '#52c41a', tagColor: 'green', icon: '✅',
    title: 'L3 · 轨迹留痕与评测', tag: '闭环',
    desc: '每次执行的 Thread / Trace / Span 全量留痕，命中率、工具准确率、任务成功率进入测评体系，异常回流 BadCase。',
    points: [
      'trace 记录每一轮模型调用与工具执行',
      '指标进入四层评测并做版本对比',
      '可观测异常自动入池，沉淀黄金集',
    ],
    next: '',
  },
]

const summarySize = computed(() => {
  const s = props.skill || {}
  const base = `${s.name || ''} ${s.description || ''} ${s.slug || ''} v${s.version || ''}`
  return base.trim().length
})
const templateSize = computed(() => (props.skill?.promptTemplate || '').length)
const savingRatio = computed(() => {
  const full = templateSize.value
  const summary = summarySize.value
  if (!full) return '-'
  const ratio = Math.max(0, Math.round((1 - summary / Math.max(1, full)) * 100))
  return `约 ${ratio}%`
})
</script>

<style scoped>
.skill-progressive { font-size: 13px; }
.spl-intro { display: flex; gap: 12px; align-items: flex-start; padding: 14px 16px; border: 1px solid var(--color-border); border-left: 3px solid #1890ff; border-radius: 8px; background: var(--color-bg-layout); margin-bottom: 16px; }
.spl-intro-icon { font-size: 22px; }
.spl-intro-title { font-weight: 600; font-size: 14px; margin-bottom: 4px; }
.spl-intro-desc { font-size: 12px; color: var(--color-text-secondary); line-height: 1.6; }
.spl-pipeline { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10px; }
.spl-level { position: relative; }
.spl-level-badge { display: flex; align-items: center; gap: 6px; margin-bottom: 6px; }
.spl-lv-tag { display: inline-flex; align-items: center; justify-content: center; background: var(--lv-color); color: #fff; border-radius: 4px; padding: 1px 7px; font-size: 11px; font-weight: 700; }
.spl-lv-name { font-size: 12px; font-weight: 600; color: var(--lv-color); }
.spl-level-card { border: 1px solid var(--color-border); border-top: 3px solid var(--lv-color); border-radius: 8px; padding: 10px 12px; height: calc(100% - 26px); background: var(--color-bg-container); }
.spl-lv-head { display: flex; align-items: center; gap: 6px; margin-bottom: 6px; flex-wrap: wrap; }
.spl-lv-icon { font-size: 15px; }
.spl-lv-title { font-size: 12px; font-weight: 600; }
.spl-lv-desc { font-size: 11px; color: var(--color-text-secondary); line-height: 1.5; margin-bottom: 8px; }
.spl-lv-points { display: flex; flex-direction: column; gap: 3px; }
.spl-point { display: flex; gap: 4px; font-size: 11px; color: var(--color-text-secondary); line-height: 1.4; }
.spl-point-mark { color: var(--lv-color); font-weight: 700; }
.spl-connector { position: absolute; right: -11px; top: 6px; text-align: center; z-index: 2; display: flex; flex-direction: column; align-items: center; }
.spl-connector span { color: var(--color-text-tertiary); font-size: 11px; }
.spl-connector em { font-size: 9px; color: var(--color-text-tertiary); font-style: normal; white-space: nowrap; }
.spl-profile { margin-top: 18px; border: 1px solid var(--color-border); border-radius: 8px; padding: 12px 14px; }
.spl-profile-title { font-weight: 600; font-size: 13px; margin-bottom: 10px; }
.spl-profile-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 10px; }
.spl-pf-item { display: flex; flex-direction: column; gap: 2px; padding: 8px 10px; border-radius: 6px; background: var(--color-bg-layout); }
.spl-pf-item span { font-size: 11px; color: var(--color-text-secondary); }
.spl-pf-item b { font-size: 13px; }
.spl-pf-item b.spl-save { color: #52c41a; }
.spl-profile-note { margin-top: 10px; font-size: 11px; color: var(--color-text-secondary); line-height: 1.6; }
.spl-profile-note code { background: var(--color-bg-layout); padding: 1px 4px; border-radius: 3px; }
@media (max-width: 1100px) { .spl-pipeline { grid-template-columns: repeat(2, 1fr); } .spl-connector { display: none; } }
</style>
