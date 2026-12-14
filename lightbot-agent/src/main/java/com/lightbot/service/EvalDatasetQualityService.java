package com.lightbot.service;

import com.lightbot.entity.EvalDatasetItem;

import java.util.List;
import java.util.Map;

/**
 * 黄金集质量治理服务（数据飞轮阶段二）。
 */
public interface EvalDatasetQualityService {

    /** 标注难度/质量层/标签，并重算去重指纹。 */
    EvalDatasetItem annotate(Long itemId, String difficulty, String qualityTier, List<String> tags);

    /** 覆盖度统计：total/active/byDifficulty/byTier/duplicateGroups。 */
    Map<String, Object> coverage(Long datasetId);

    /** 指纹重复分组（>=2 条）。 */
    List<Map<String, Object>> duplicates(Long datasetId);

    /** 纯函数：normalize(input+reference_output) 后 SHA-256。 */
    static String fingerprint(String input, String referenceOutput) {
        String a = normalize(input);
        String b = normalize(referenceOutput);
        String raw = a + "\u0000" + b;
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : digest) sb.append(String.format("%02x", x & 0xff));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static String normalize(String s) {
        if (s == null) return "";
        return s.trim().replaceAll("\\s+", " ").toLowerCase();
    }

    /** 纯函数：覆盖度分布统计。 */
    static Map<String, Object> computeCoverage(List<EvalDatasetItem> items) {
        int total = items == null ? 0 : items.size();
        int active = 0;
        Map<String, Integer> byDifficulty = new java.util.LinkedHashMap<>();
        Map<String, Integer> byTier = new java.util.LinkedHashMap<>();
        Map<String, Long> fpCount = new java.util.HashMap<>();
        if (items != null) {
            for (EvalDatasetItem it : items) {
                if (Boolean.TRUE.equals(it.getIsActive())) active++;
                String d = it.getDifficulty() == null ? "UNKNOWN" : it.getDifficulty();
                String t = it.getQualityTier() == null ? "UNKNOWN" : it.getQualityTier();
                byDifficulty.merge(d, 1, Integer::sum);
                byTier.merge(t, 1, Integer::sum);
                if (it.getFingerprint() != null) fpCount.merge(it.getFingerprint(), 1L, Long::sum);
            }
        }
        long duplicateGroups = fpCount.values().stream().filter(c -> c >= 2).count();
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("total", total);
        out.put("active", active);
        out.put("byDifficulty", byDifficulty);
        out.put("byTier", byTier);
        out.put("duplicateGroups", duplicateGroups);
        return out;
    }

    /** 纯函数：按 fingerprint 分组返回重复（>=2）条目 id 列表。 */
    static List<Map<String, Object>> computeDuplicates(List<EvalDatasetItem> items) {
        if (items == null || items.isEmpty()) return List.of();
        Map<String, List<Long>> grouped = new java.util.LinkedHashMap<>();
        for (EvalDatasetItem it : items) {
            if (it.getFingerprint() == null) continue;
            grouped.computeIfAbsent(it.getFingerprint(), k -> new java.util.ArrayList<>()).add(it.getId());
        }
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        grouped.forEach((fp, ids) -> {
            if (ids.size() >= 2) {
                out.add(Map.of("fingerprint", fp, "count", ids.size(), "itemIds", ids));
            }
        });
        return out;
    }
}
