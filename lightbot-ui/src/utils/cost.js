/**
 * Token 成本换算工具
 *
 * 计价口径：100 万 token = 100 元，即 1 token = 0.0001 元（¥0.0001/token）。
 * 项目中所有“Token 消耗”统一显示为人民币金额，原始 token 数作为副信息保留。
 */

/** 每百万 token 单价（元） */
export const PRICE_PER_MILLION_TOKENS = 100

/** token 数 → 元 */
export function tokensToYuan(tokens) {
  if (tokens == null || tokens === '' || Number.isNaN(Number(tokens))) return null
  return (Number(tokens) / 1_000_000) * PRICE_PER_MILLION_TOKENS
}

/**
 * 金额格式化（带 ¥ 符号）。
 * - 超大额用千分位；
 * - 小于 1 元保留 3 位小数，小于 1 分保留 4 位，避免小额显示为 ¥0。
 */
export function formatCost(tokens) {
  const yuan = tokensToYuan(tokens)
  if (yuan == null) return '-'
  if (yuan === 0) return '¥0'
  if (yuan < 0.01) return '¥' + yuan.toFixed(4)
  if (yuan < 1) return '¥' + yuan.toFixed(3)
  if (yuan < 1000) return '¥' + yuan.toFixed(2)
  return '¥' + yuan.toLocaleString('zh-CN', { maximumFractionDigits: 1 })
}

/** 金额 + 原始 token 数的组合文案（用于 tooltip / 副信息） */
export function costDetail(tokens) {
  const cost = formatCost(tokens)
  const num = tokens == null || tokens === '' ? '-' : Number(tokens).toLocaleString('zh-CN')
  return `${cost}（${num} tokens）`
}
