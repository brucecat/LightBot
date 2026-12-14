package com.lightbot.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.entity.EvalDatasetItem;
import com.lightbot.mapper.EvalDatasetItemMapper;
import com.lightbot.service.impl.EvalDatasetQualityServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 黄金集质量治理特征测试（数据飞轮阶段二）。
 */
class EvalDatasetQualityServiceTest {

    private EvalDatasetItemMapper itemMapper;
    private EvalDatasetQualityService service;

    @BeforeEach
    void setUp() {
        itemMapper = Mockito.mock(EvalDatasetItemMapper.class);
        service = new EvalDatasetQualityServiceImpl(itemMapper, new ObjectMapper());
    }

    private EvalDatasetItem item(long id, String diff, String tier, boolean active, String fp) {
        EvalDatasetItem it = new EvalDatasetItem();
        it.setId(id);
        it.setDifficulty(diff);
        it.setQualityTier(tier);
        it.setIsActive(active);
        it.setFingerprint(fp);
        return it;
    }

    // ---------- 纯函数：fingerprint ----------

    @Test
    void fingerprint_normalizesWhitespaceAndCase() {
        String a = EvalDatasetQualityService.fingerprint("  Hello   WORLD ", "Ref A");
        String b = EvalDatasetQualityService.fingerprint("hello world", "ref a");
        assertEquals(a, b);
        assertEquals(64, a.length()); // SHA-256 hex
    }

    @Test
    void fingerprint_differentContent_differs() {
        String a = EvalDatasetQualityService.fingerprint("q1", "r1");
        String b = EvalDatasetQualityService.fingerprint("q2", "r1");
        assertNotEquals(a, b);
    }

    // ---------- 纯函数：coverage ----------

    @Test
    void computeCoverage_distributionAndDuplicates() {
        List<EvalDatasetItem> items = List.of(
                item(1, "EASY", "CORE", true, "fp1"),
                item(2, "HARD", "REDLINE", true, "fp1"),  // 与 1 重复
                item(3, "EASY", "REGRESSION", false, "fp2"));
        Map<String, Object> c = EvalDatasetQualityService.computeCoverage(items);
        assertEquals(3, c.get("total"));
        assertEquals(2, c.get("active"));
        assertEquals(2, ((Map<?, ?>) c.get("byDifficulty")).get("EASY"));
        assertEquals(1L, c.get("duplicateGroups"));
    }

    // ---------- 纯函数：duplicates ----------

    @Test
    void computeDuplicates_groupsByFingerprint() {
        List<EvalDatasetItem> items = List.of(
                item(1, "EASY", "CORE", true, "fp1"),
                item(2, "EASY", "CORE", true, "fp1"),
                item(3, "EASY", "CORE", true, "fp2"));
        List<Map<String, Object>> dup = EvalDatasetQualityService.computeDuplicates(items);
        assertEquals(1, dup.size());
        assertEquals(2, dup.get(0).get("count"));
        assertEquals(List.of(1L, 2L), dup.get(0).get("itemIds"));
    }

    // ---------- annotate 重算指纹 ----------

    @Test
    void annotate_shouldUpdateFieldsAndRecomputeFingerprint() throws Exception {
        EvalDatasetItem it = item(1, "MEDIUM", "REGRESSION", true, null);
        String content = new ObjectMapper().writeValueAsString(
                Map.of("input", "Hello World", "reference_output", "Ref"));
        it.setDataContent(content);
        when(itemMapper.selectById(1L)).thenReturn(it);

        EvalDatasetItem out = service.annotate(1L, "HARD", "REDLINE", List.of("边界", "历史翻车"));

        assertEquals("HARD", out.getDifficulty());
        assertEquals("REDLINE", out.getQualityTier());
        assertNotNull(out.getFingerprint());
        assertEquals(64, out.getFingerprint().length());
        ArgumentCaptor<EvalDatasetItem> cap = ArgumentCaptor.forClass(EvalDatasetItem.class);
        verify(itemMapper, times(1)).updateById(cap.capture());
        assertEquals("HARD", cap.getValue().getDifficulty());
    }

    // ---------- coverage / duplicates 走 Mapper ----------

    @Test
    void coverage_delegatesToMapper() {
        when(itemMapper.selectList(any(Wrapper.class))).thenReturn(List.of(
                item(1, "EASY", "CORE", true, "fp1")));
        Map<String, Object> c = service.coverage(999L);
        assertEquals(1, c.get("total"));
        verify(itemMapper, times(1)).selectList(any(Wrapper.class));
    }

    @Test
    void duplicates_delegatesToMapper() {
        when(itemMapper.selectList(any(Wrapper.class))).thenReturn(List.of(
                item(1, "EASY", "CORE", true, "fp1"),
                item(2, "EASY", "CORE", true, "fp1")));
        List<Map<String, Object>> d = service.duplicates(999L);
        assertEquals(1, d.size());
    }
}
