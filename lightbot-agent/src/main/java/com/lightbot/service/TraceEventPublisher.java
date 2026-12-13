package com.lightbot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lightbot.entity.LlmTrace;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.*;

/**
 * 把 llm_trace 记录发布到 Kafka，供远端 Flink 作业做实时异常检测。
 *
 * <p>通过环境变量 KAFKA_BOOTSTRAP_SERVERS / KAFKA_TRACE_TOPIC 配置。
 * 未配置或发送失败时静默降级，不影响主链路（本地 ObsAnomalyDetector 兜底）。</p>
 */
@Slf4j
@Component
public class TraceEventPublisher {

    @Value("${KAFKA_BOOTSTRAP_SERVERS:}")
    private String bootstrapServers;

    @Value("${KAFKA_TRACE_TOPIC:lightbot-trace-events}")
    private String topic;

    private final ObjectMapper objectMapper;
    private volatile KafkaProducer<String, String> producer;

    public TraceEventPublisher(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        if (bootstrapServers == null || bootstrapServers.isBlank()) {
            log.info("[可观测] 未配置 KAFKA_BOOTSTRAP_SERVERS，Flink 事件发布关闭（本地检测兜底）");
            return;
        }
        try {
            Properties p = new Properties();
            p.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
            p.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            p.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            p.put(ProducerConfig.ACKS_CONFIG, "1");
            p.put(ProducerConfig.RETRIES_CONFIG, 2);
            p.put(ProducerConfig.LINGER_MS_CONFIG, 100);
            // broker 通告容器主机名 kafka1:9092，本地无法解析；用所有 DNS IP 兜底
            p.put(ProducerConfig.CLIENT_DNS_LOOKUP_CONFIG, "use_all_dns_ips");
            producer = new KafkaProducer<>(p);
            log.info("[可观测] Kafka 事件发布已启用: {} -> {}", bootstrapServers, topic);
        } catch (Exception e) {
            log.warn("[可观测] Kafka producer 初始化失败: {}", e.getMessage());
        }
    }

    /** requestId -> 稳定正整数（避免 Flink 侧 id 为 0 导致误关联）。 */
    private static long stableId(String requestId) {
        if (requestId == null || requestId.isEmpty()) {
            return Math.abs(System.nanoTime() % 1_000_000_000L) + 1_000_000_000L;
        }
        long h = 0;
        for (int i = 0; i < requestId.length(); i++) {
            h = h * 31 + requestId.charAt(i);
        }
        return Math.abs(h % 1_000_000_000_000L) + 1_000_000_000_000L;
    }

    public void publish(LlmTrace trace) {
        KafkaProducer<String, String> kp = producer;
        if (kp == null || trace == null) return;
        try {
            Map<String, Object> event = new LinkedHashMap<>();
            // recordTrace 异步写入时 id 可能尚未回填，用 requestId 派生稳定 long 兜底，
            // 保证 Flink 侧能正确关联 trace（真实 id 优先）。
            Long traceId = trace.getId() != null ? trace.getId() : stableId(trace.getRequestId());
            event.put("id", traceId);
            event.put("request_id", trace.getRequestId());
            event.put("session_id", trace.getSessionId());
            event.put("user_id", trace.getUserId());
            event.put("agent_id", trace.getAgentId());
            event.put("agent_name", trace.getAgentName());
            event.put("model", trace.getModel());
            event.put("status", trace.getStatus());
            event.put("input_tokens", trace.getInputTokens());
            event.put("output_tokens", trace.getOutputTokens());
            event.put("total_tokens", trace.getTotalTokens());
            event.put("tool_call_count", trace.getToolCallCount());
            event.put("total_duration_ms", trace.getTotalDurationMs());
            event.put("spans", trace.getSpans());
            event.put("error_message", trace.getErrorMessage());
            event.put("event_time", new java.sql.Timestamp(System.currentTimeMillis()).toLocalDateTime().toString());
            kp.send(new ProducerRecord<>(topic, String.valueOf(trace.getId()), objectMapper.writeValueAsString(event)));
        } catch (Exception e) {
            log.warn("[可观测] Kafka 事件发布失败: requestId={}, error={}", trace.getRequestId(), e.getMessage());
        }
    }

    @PreDestroy
    public void close() {
        if (producer != null) {
            try { producer.flush(); producer.close(); } catch (Exception ignored) {}
        }
    }
}
