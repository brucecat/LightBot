<template>
  <div class="eval-flow" :class="{ compact: compact }">
    <div v-if="!compact" class="ef-head">
      <div>
        <div class="ef-title">测评体系全流程</div>
        <div class="ef-sub">能力集 / 回归集 / 红线集 → 版本化运行 → 四层指标 → 门禁 → 灰度对比 → 上线报告 → BadCase 回流</div>
      </div>
      <a-tag color="blue">与 RAG 评测独立</a-tag>
    </div>

    <div class="ef-canvas">
      <div v-for="(stage, si) in stages" :key="si" class="ef-stage">
        <div class="ef-stage-head" :style="{ '--stage-color': stage.color }">
          <span class="ef-stage-no">{{ si + 1 }}</span>
          <span class="ef-stage-name">{{ stage.name }}</span>
          <span class="ef-stage-en">{{ stage.en }}</span>
        </div>
        <div class="ef-nodes">
          <div v-for="(node, ni) in stage.nodes" :key="ni" class="ef-node" :style="{ '--node-color': node.color || stage.color }">
            <div class="ef-node-icon">{{ node.icon }}</div>
            <div class="ef-node-body">
              <div class="ef-node-title">{{ node.title }}</div>
              <div class="ef-node-desc">{{ node.desc }}</div>
            </div>
          </div>
        </div>
        <div v-if="si < stages.length - 1" class="ef-arrow">
          <span>↓</span>
          <em v-if="stage.flow">{{ stage.flow }}</em>
        </div>
      </div>
    </div>

    <div v-if="!compact" class="ef-legend">
      <div class="ef-legend-item"><span class="dot" style="background:#52c41a"></span>结果层：命中 / 成功 / pass@k</div>
      <div class="ef-legend-item"><span class="dot" style="background:#722ed1"></span>过程层：工具准确率 / 步数</div>
      <div class="ef-legend-item"><span class="dot" style="background:#1890ff"></span>效率层：延迟 / Token</div>
      <div class="ef-legend-item"><span class="dot" style="background:#fa8c16"></span>风险层：红线 / BadCase</div>
    </div>
  </div>
</template>

<script setup>
defineProps({ compact: { type: Boolean, default: false } })

const stages = [
  {
    name: '用例集建设', en: 'Dataset', color: '#1890ff', flow: '版本快照锁定',
    nodes: [
      { icon: '📗', title: '能力集', desc: '覆盖各类 Skill 意图与工作流' },
      { icon: '📘', title: '回归集', desc: '历史 BadCase + 关键路径' },
      { icon: '📕', title: '红线集', desc: '安全 / 合规 / 禁止行为' },
    ],
  },
  {
    name: '版本化运行', en: 'Versioned Run', color: '#722ed1', flow: '双轮执行',
    nodes: [
      { icon: '🏷️', title: '版本绑定', desc: 'Agent v · Skill v · 数据集 v' },
      { icon: '1️⃣', title: '第一轮 · 意图命中', desc: '摘要注入 → 模型识别 → read_skill' },
      { icon: '2️⃣', title: '第二轮 · 依赖执行', desc: '加载依赖工具 → 完成工作流' },
      { icon: '🎯', title: 'trials', desc: 'pass@k 多次采样' },
    ],
  },
  {
    name: '轨迹采集', en: 'Trace', color: '#13c2c2', flow: '逐条用例留痕',
    nodes: [
      { icon: '🧵', title: 'Thread', desc: '一条长对话 = 一个 thread' },
      { icon: '🔎', title: 'Trace', desc: '每次提问 = 一条 trace' },
      { icon: '📊', title: 'Span', desc: '每个节点步骤 = 一个 span' },
    ],
  },
  {
    name: '四层指标', en: 'Metrics', color: '#52c41a', flow: '汇总 + Judge',
    nodes: [
      { icon: '✅', title: '结果层', desc: 'skill_hit / task_success / pass@k', color: '#52c41a' },
      { icon: '⚙️', title: '过程层', desc: 'tool_accuracy / avg_steps', color: '#722ed1' },
      { icon: '⏱️', title: '效率层', desc: 'latency / token', color: '#1890ff' },
      { icon: '🛡️', title: '风险层', desc: '红线命中 / judge 评分', color: '#fa8c16' },
    ],
  },
  {
    name: '门禁与对比', en: 'Gate & Compare', color: '#fa8c16', flow: '决策判定',
    nodes: [
      { icon: '🚦', title: '上线门禁', desc: '阈值校验 → PASS / FAIL' },
      { icon: '⚖️', title: '版本对比', desc: 'v1 ↔ v2 指标回退检测' },
      { icon: '🔁', title: '灰度管控', desc: 'REVIEW 时人工裁决' },
    ],
  },
  {
    name: '报告与闭环', en: 'Report & Loop', color: '#eb2f96', flow: '',
    nodes: [
      { icon: '📄', title: '上线报告', desc: 'MD / JSON 导出' },
      { icon: '🐛', title: 'BadCase 回流', desc: '可观测异常自动入池' },
      { icon: '🏅', title: '黄金集沉淀', desc: '人工裁决 → 回归集' },
    ],
  },
]
</script>

<style scoped>
.eval-flow { font-size: 13px; color: var(--color-text-primary); }
.ef-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 14px; gap: 12px; }
.ef-title { font-size: 15px; font-weight: 600; margin-bottom: 3px; }
.ef-sub { font-size: 12px; color: var(--color-text-secondary); }
.ef-canvas { border: 1px solid var(--color-border); border-radius: 10px; padding: 14px; background: var(--color-bg-layout); }
.ef-stage { position: relative; }
.ef-stage-head { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.ef-stage-no { display: inline-flex; align-items: center; justify-content: center; width: 22px; height: 22px; border-radius: 50%; background: var(--stage-color); color: #fff; font-size: 12px; font-weight: 700; }
.ef-stage-name { font-weight: 600; font-size: 13px; color: var(--stage-color); }
.ef-stage-en { font-size: 11px; color: var(--color-text-tertiary); }
.ef-nodes { display: flex; flex-wrap: wrap; gap: 8px; }
.ef-node { flex: 1 1 160px; min-width: 150px; display: flex; align-items: flex-start; gap: 8px; padding: 8px 10px; border: 1px solid var(--color-border); border-left: 3px solid var(--node-color); border-radius: 8px; background: var(--color-bg-container); }
.ef-node-icon { font-size: 16px; line-height: 1.2; }
.ef-node-body { min-width: 0; }
.ef-node-title { font-size: 12px; font-weight: 600; margin-bottom: 2px; }
.ef-node-desc { font-size: 11px; color: var(--color-text-secondary); line-height: 1.4; }
.ef-arrow { text-align: center; height: 30px; margin: 2px 0; position: relative; }
.ef-arrow span { display: block; color: var(--color-primary); font-size: 16px; line-height: 16px; }
.ef-arrow em { font-size: 10px; color: var(--color-text-tertiary); font-style: normal; }
.ef-legend { display: flex; flex-wrap: wrap; gap: 16px; margin-top: 12px; font-size: 11px; color: var(--color-text-secondary); }
.ef-legend-item { display: flex; align-items: center; gap: 5px; }
.ef-legend-item .dot { width: 8px; height: 8px; border-radius: 50%; display: inline-block; }
.eval-flow.compact .ef-canvas { padding: 10px; }
</style>
