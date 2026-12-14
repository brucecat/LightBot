package com.lightbot.service.impl;

import com.lightbot.dto.ChatSignalRequestDTO;
import com.lightbot.entity.Message;
import com.lightbot.entity.MessageFeedback;
import com.lightbot.mapper.MessageFeedbackMapper;
import com.lightbot.service.MessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 隐式信号采集的特征测试：查重、字段快照、非法信号拒绝。
 */
class ChatSignalServiceTest {

    private MessageFeedbackMapper feedbackMapper;
    private MessageService messageService;
    private ChatSignalServiceImpl service;

    @BeforeEach
    void setUp() {
        feedbackMapper = Mockito.mock(MessageFeedbackMapper.class);
        messageService = Mockito.mock(MessageService.class);
        service = new ChatSignalServiceImpl(feedbackMapper, messageService);
    }

    private ChatSignalRequestDTO dto(String signal, Map<String, Object> meta) {
        ChatSignalRequestDTO d = new ChatSignalRequestDTO();
        d.setMessageId(1001L);
        d.setSignalType(signal);
        d.setMetadata(meta);
        return d;
    }

    @Test
    void record_newSignal_shouldInsertWithSnapshot() {
        when(feedbackMapper.selectOne(any())).thenReturn(null);
        Message msg = new Message();
        msg.setId(1001L);
        msg.setSessionId(2002L);
        msg.setContent("原始回答");
        when(messageService.getById(1001L)).thenReturn(msg);

        MessageFeedback result = service.record(42L, dto("retry", Map.of("attempt", 2)));

        assertNotNull(result);
        assertEquals("retry", result.getSignalType());
        assertEquals(42L, result.getUserId());
        assertEquals(2002L, result.getSessionId());
        ArgumentCaptor<MessageFeedback> cap = ArgumentCaptor.forClass(MessageFeedback.class);
        verify(feedbackMapper, times(1)).insert(cap.capture());
        assertTrue(cap.getValue().getMetadata().contains("attempt"));
    }

    @Test
    void record_duplicateSignal_shouldUpdateNotInsert() {
        MessageFeedback existing = new MessageFeedback();
        existing.setId(9L);
        existing.setSignalType("retry");
        existing.setMetadata("{}");
        when(feedbackMapper.selectOne(any())).thenReturn(existing);

        MessageFeedback result = service.record(42L, dto("retry", Map.of("attempt", 3)));

        assertEquals(9L, result.getId());
        verify(feedbackMapper, never()).insert(any(MessageFeedback.class));
        verify(feedbackMapper, times(1)).updateById(any(MessageFeedback.class));
    }

    @Test
    void record_invalidSignal_shouldThrow() {
        assertThrows(IllegalArgumentException.class,
                () -> service.record(42L, dto("unknown_signal", Map.of())));
        verifyNoInteractions(feedbackMapper);
    }
}
