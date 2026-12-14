package com.lightbot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.entity.EvalBadCase;
import com.lightbot.entity.EvalDatasetItem;
import com.lightbot.mapper.EvalBadCaseMapper;
import com.lightbot.mapper.EvalDatasetItemMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * BadCase 转黄金集条目的特征测试：dataContent 结构、回填与幂等。
 */
class BadCaseToDatasetTest {

    private EvalBadCaseMapper badCaseMapper;
    private EvalDatasetItemMapper itemMapper;
    private BadCaseToDatasetService service;

    @BeforeEach
    void setUp() {
        badCaseMapper = Mockito.mock(EvalBadCaseMapper.class);
        itemMapper = Mockito.mock(EvalDatasetItemMapper.class);
        service = new BadCaseToDatasetService(badCaseMapper, itemMapper, new ObjectMapper());
    }

    private EvalBadCase badCase(long id) {
        EvalBadCase bc = new EvalBadCase();
        bc.setId(id);
        bc.setInput("如何重置密码");
        bc.setActualOutput("错误的回答");
        bc.setStatus("PENDING");
        return bc;
    }

    @Test
    void convert_shouldCreateItemWithInputAndReference() throws Exception {
        when(badCaseMapper.selectById(88L)).thenReturn(badCase(88L));

        EvalDatasetItem item = service.convertBadCaseToDatasetItem(88L, 900L, "正确的重置步骤");

        assertNotNull(item);
        assertEquals(900L, item.getDatasetId());
        ArgumentCaptor<EvalDatasetItem> cap = ArgumentCaptor.forClass(EvalDatasetItem.class);
        verify(itemMapper, times(1)).insert(cap.capture());
        com.fasterxml.jackson.databind.JsonNode data = new ObjectMapper().readTree(cap.getValue().getDataContent());
        assertEquals("如何重置密码", data.get("input").asText());
        assertEquals("正确的重置步骤", data.get("reference_output").asText());
    }

    @Test
    void convert_shouldBackfillBadCaseAndMarkConverted() {
        EvalBadCase bc = badCase(88L);
        when(badCaseMapper.selectById(88L)).thenReturn(bc);
        org.mockito.Mockito.doAnswer(inv -> {
            EvalDatasetItem inserted = inv.getArgument(0);
            inserted.setId(12345L);
            return 1;
        }).when(itemMapper).insert(any(EvalDatasetItem.class));

        service.convertBadCaseToDatasetItem(88L, 900L, "答案");

        assertEquals("CONVERTED", bc.getStatus());
        assertEquals(900L, bc.getDatasetId());
        assertEquals(12345L, bc.getDatasetItemId());
        verify(badCaseMapper, times(1)).updateById(bc);
    }

    @Test
    void convert_alreadyConverted_shouldThrow() {
        EvalBadCase bc = badCase(88L);
        bc.setStatus("CONVERTED");
        when(badCaseMapper.selectById(88L)).thenReturn(bc);

        assertThrows(IllegalStateException.class,
                () -> service.convertBadCaseToDatasetItem(88L, 900L, "答案"));
        verify(itemMapper, never()).insert(any(EvalDatasetItem.class));
    }
}
