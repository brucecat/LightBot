package com.lightbot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.common.BizException;
import com.lightbot.entity.EvalBadCase;
import com.lightbot.entity.EvalDatasetItem;
import com.lightbot.enums.ErrorCode;
import com.lightbot.mapper.EvalBadCaseMapper;
import com.lightbot.mapper.EvalDatasetItemMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * BadCase 转黄金集条目（数据飞轮：评估 → 优化 的资产沉淀）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BadCaseToDatasetService {

    private final EvalBadCaseMapper badCaseMapper;
    private final EvalDatasetItemMapper itemMapper;
    private final ObjectMapper objectMapper;

    /**
     * 把一个 BadCase 转成指定数据集的评测条目。
     *
     * @param badCaseId      BadCase ID
     * @param datasetId      目标数据集
     * @param expectedOutput 人工标注的期望输出
     * @return 新建的数据集条目
     */
    @Transactional
    public EvalDatasetItem convertBadCaseToDatasetItem(Long badCaseId, Long datasetId, String expectedOutput) {
        EvalBadCase bc = badCaseMapper.selectById(badCaseId);
        if (bc == null) throw new BizException(ErrorCode.BAD_REQUEST);
        if ("CONVERTED".equals(bc.getStatus())) {
            throw new IllegalStateException("BadCase 已转入黄金集: " + badCaseId);
        }

        Map<String, Object> content = new LinkedHashMap<>();
        content.put("input", bc.getInput());
        content.put("reference_output", expectedOutput);
        content.put("source", "badcase");
        content.put("source_bad_case_id", badCaseId);

        EvalDatasetItem item = new EvalDatasetItem();
        item.setDatasetId(datasetId);
        try {
            item.setDataContent(objectMapper.writeValueAsString(content));
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST);
        }
        itemMapper.insert(item);

        bc.setDatasetId(datasetId);
        bc.setDatasetItemId(item.getId());
        bc.setExpectedOutput(expectedOutput);
        bc.setStatus("CONVERTED");
        badCaseMapper.updateById(bc);
        log.info("[飞轮] BadCase 转黄金集: badCaseId={}, datasetId={}, itemId={}", badCaseId, datasetId, item.getId());
        return item;
    }
}
