package com.lightbot.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.common.BizException;
import com.lightbot.entity.EvalDatasetItem;
import com.lightbot.enums.ErrorCode;
import com.lightbot.mapper.EvalDatasetItemMapper;
import com.lightbot.service.EvalDatasetQualityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 黄金集质量治理服务实现（数据飞轮阶段二）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvalDatasetQualityServiceImpl implements EvalDatasetQualityService {

    private final EvalDatasetItemMapper itemMapper;
    private final ObjectMapper objectMapper;

    @Override
    public EvalDatasetItem annotate(Long itemId, String difficulty, String qualityTier, List<String> tags) {
        EvalDatasetItem item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (difficulty != null) item.setDifficulty(difficulty);
        if (qualityTier != null) item.setQualityTier(qualityTier);
        if (tags != null) {
            try {
                item.setTags(objectMapper.writeValueAsString(tags));
            } catch (Exception e) {
                throw new BizException(ErrorCode.BAD_REQUEST);
            }
        }
        item.setFingerprint(computeFingerprint(item));
        itemMapper.updateById(item);
        log.info("[黄金集治理] 标注 itemId={}, difficulty={}, tier={}", itemId, difficulty, qualityTier);
        return item;
    }

    @Override
    public Map<String, Object> coverage(Long datasetId) {
        List<EvalDatasetItem> items = itemMapper.selectList(new LambdaQueryWrapper<EvalDatasetItem>()
                .eq(EvalDatasetItem::getDatasetId, datasetId));
        return EvalDatasetQualityService.computeCoverage(items);
    }

    @Override
    public List<Map<String, Object>> duplicates(Long datasetId) {
        List<EvalDatasetItem> items = itemMapper.selectList(new LambdaQueryWrapper<EvalDatasetItem>()
                .eq(EvalDatasetItem::getDatasetId, datasetId));
        return EvalDatasetQualityService.computeDuplicates(items);
    }

    private String computeFingerprint(EvalDatasetItem item) {
        String input = null, ref = null;
        try {
            if (item.getDataContent() != null) {
                JsonNode node = objectMapper.readTree(item.getDataContent());
                if (node.has("input")) input = node.get("input").asText();
                if (node.has("reference_output")) ref = node.get("reference_output").asText();
            }
        } catch (Exception e) {
            log.warn("[黄金集治理] 解析 dataContent 失败 itemId={}: {}", item.getId(), e.getMessage());
        }
        return EvalDatasetQualityService.fingerprint(input, ref);
    }
}
