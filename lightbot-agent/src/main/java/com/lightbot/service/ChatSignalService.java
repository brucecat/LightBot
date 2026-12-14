package com.lightbot.service;

import com.lightbot.dto.ChatSignalRequestDTO;
import com.lightbot.entity.MessageFeedback;

/**
 * 隐式信号采集服务。
 * 把重试/中断/追问/采纳等隐式行为记录为可评测的反馈信号。
 */
public interface ChatSignalService {

    /** 允许的隐式信号类型 */
    java.util.Set<String> ALLOWED_SIGNALS = java.util.Set.of("retry", "interrupt", "followup", "adopt");

    /**
     * 记录一条隐式信号（按 user+message+signal 查重，存在则更新）。
     *
     * @param userId 用户ID
     * @param dto    信号请求
     * @return 落库的反馈记录
     */
    MessageFeedback record(Long userId, ChatSignalRequestDTO dto);
}
