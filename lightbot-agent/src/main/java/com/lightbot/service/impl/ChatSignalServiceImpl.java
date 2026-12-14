package com.lightbot.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.dto.ChatSignalRequestDTO;
import com.lightbot.entity.Message;
import com.lightbot.entity.MessageFeedback;
import com.lightbot.mapper.MessageFeedbackMapper;
import com.lightbot.service.ChatSignalService;
import com.lightbot.service.MessageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 隐式信号采集实现。
 */
@Service
@RequiredArgsConstructor
public class ChatSignalServiceImpl implements ChatSignalService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final MessageFeedbackMapper feedbackMapper;
    private final MessageService messageService;

    @Override
    public MessageFeedback record(Long userId, ChatSignalRequestDTO dto) {
        String signal = dto.getSignalType();
        if (!ALLOWED_SIGNALS.contains(signal)) {
            throw new IllegalArgumentException("不支持的隐式信号类型: " + signal);
        }

        MessageFeedback existing = feedbackMapper.selectOne(new LambdaQueryWrapper<MessageFeedback>()
                .eq(MessageFeedback::getUserId, userId)
                .eq(MessageFeedback::getMessageId, dto.getMessageId())
                .eq(MessageFeedback::getSignalType, signal));

        String metadata = serializeMetadata(dto.getMetadata());

        if (existing != null) {
            existing.setMetadata(metadata);
            feedbackMapper.updateById(existing);
            return existing;
        }

        MessageFeedback fb = new MessageFeedback();
        fb.setUserId(userId);
        fb.setMessageId(dto.getMessageId());
        fb.setSignalType(signal);
        fb.setRating(signal); // 隐式信号用 signal 作为 rating 值，区别于 like/dislike
        fb.setMetadata(metadata);

        Message msg = messageService.getById(dto.getMessageId());
        if (msg != null) {
            fb.setSessionId(msg.getSessionId());
        }
        feedbackMapper.insert(fb);
        return fb;
    }

    private String serializeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return "{}";
        }
        try {
            return MAPPER.writeValueAsString(metadata);
        } catch (Exception e) {
            return "{}";
        }
    }
}
