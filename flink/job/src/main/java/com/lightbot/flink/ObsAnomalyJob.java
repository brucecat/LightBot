package com.lightbot.flink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.flink.api.common.functions.FlatMapFunction;
import org.apache.flink.api.common.functions.RichFlatMapFunction;
import org.apache.flink.api.common.serialization.SimpleStringSchema;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.streaming.connectors.kafka.FlinkKafkaConsumer;
import org.apache.flink.util.Collector;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicLong;

/**
 * LightBot 可观测 · Flink 主动监控作业（直写 PostgreSQL 版）。
 *
 * <p>Kafka(trace_events) -> 四类异常检测 -> obs_anomaly_event（幂等）-> quality 类自动入 eval_bad_case。</p>
 * <p>四类异常：编排超时 / token 成本异常 / 重试风暴 / 质量异常，与本地 ObsAnomalyDetector、SQL 版保持一致。</p>
 *
 * <p>配置（均有默认值，可用 -D 或 main 参数按顺序覆盖）：</p>
 * <ol>
 *   <li>bootstrap.servers  默认 111.228.10.93:9092</li>
 *   <li>topic              默认 lightbot-trace-events</li>
 *   <li>jdbc.url           默认 jdbc:postgresql://111.228.10.93:5432/lightbot</li>
 *   <li>jdbc.user          默认 devflow</li>
 *   <li>jdbc.password      默认 devflow</li>
 * </ol>
 */
public class ObsAnomalyJob {

    static final ObjectMapper MAPPER = new ObjectMapper();

    public static void main(String[] args) throws Exception {
        String bootstrap = arg(args, 0, "bootstrap.servers", "111.228.10.93:9092");
        String topic = arg(args, 1, "topic", "lightbot-trace-events");
        String jdbcUrl = arg(args, 2, "jdbc.url", "jdbc:postgresql://111.228.10.93:5432/lightbot");
        String jdbcUser = arg(args, 3, "jdbc.user", "devflow");
        String jdbcPass = arg(args, 4, "jdbc.password", "devflow");

        StreamExecutionEnvironment env = StreamExecutionEnvironment.getExecutionEnvironment();
        env.setParallelism(1); // 单 slot 集群 + 便于幂等去重

        Properties kafka = new Properties();
        kafka.setProperty("bootstrap.servers", bootstrap);
        kafka.setProperty("group.id", "lightbot-obs-monitor-flink");
        kafka.setProperty("auto.offset.reset", "latest");

        FlinkKafkaConsumer<String> source = new FlinkKafkaConsumer<>(topic, new SimpleStringSchema(), kafka);
        source.setStartFromLatest();

        DataStream<String> raw = env.addSource(source, "trace-events-kafka");

        // 解析 JSON -> 检测四类异常
        DataStream<Anomaly> anomalies = raw.flatMap(new DetectAnomalies());

        // 写库：obs_anomaly_event 幂等 + quality 自动入 BadCase
        anomalies.flatMap(new JdbcAnomalySink(jdbcUrl, jdbcUser, jdbcPass)).name("jdbc-anomaly-sink");

        env.execute("lightbot-obs-anomaly-detection");
    }

    private static String arg(String[] args, int idx, String sysProp, String def) {
        if (args != null && args.length > idx && !blank(args[idx])) return args[idx];
        String v = System.getProperty(sysProp);
        return blank(v) ? def : v;
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** 一条 trace 事件的最小模型（字段对齐 TraceEventPublisher）。 */
    public static class TraceEvent {
        long id;
        Long sessionId;
        Long userId;
        Long agentId;
        String requestId;
        String agentName;
        String status;
        int inputTokens;
        int outputTokens;
        int totalTokens;
        int toolCallCount;
        long totalDurationMs;
        String errorMessage;
        String spans;
    }

    /** 异常记录。 */
    public static class Anomaly {
        String type;
        String severity;
        Long sessionId;
        Long traceId;
        String requestId;
        Long userId;
        Long agentId;
        String spanName;
        double metricValue;
        double thresholdValue;
        String detail;
        String fingerprint;
        boolean toBadCase;
    }

    /** 四类异常检测。 */
    public static class DetectAnomalies implements FlatMapFunction<String, Anomaly> {
        @Override
        public void flatMap(String json, Collector<Anomaly> out) {
            TraceEvent t;
            try {
                JsonNode n = MAPPER.readTree(json);
                t = new TraceEvent();
                t.id = n.path("id").asLong(0L);
                t.sessionId = num(n, "session_id");
                t.userId = num(n, "user_id");
                t.agentId = num(n, "agent_id");
                t.requestId = text(n, "request_id");
                t.agentName = text(n, "agent_name");
                t.status = text(n, "status");
                t.inputTokens = n.path("input_tokens").asInt(0);
                t.outputTokens = n.path("output_tokens").asInt(0);
                t.totalTokens = n.path("total_tokens").asInt(0);
                t.toolCallCount = n.path("tool_call_count").asInt(0);
                t.totalDurationMs = n.path("total_duration_ms").asLong(0L);
                t.errorMessage = text(n, "error_message");
                t.spans = text(n, "spans");
            } catch (Exception e) {
                return; // 脏数据忽略
            }

            // 1. 编排超时：>3s 且显著偏高，>15s 判 critical
            if (t.totalDurationMs > 3000) {
                Anomaly a = base(t, "timeout", t.totalDurationMs > 15000 ? "critical" : "warning");
                a.spanName = "trace";
                a.metricValue = t.totalDurationMs;
                a.thresholdValue = 3000;
                a.detail = "trace 耗时 " + t.totalDurationMs + "ms 超过编排超时阈值 3000ms";
                a.fingerprint = "timeout:" + t.id + ":trace";
                out.collect(a);
            }

            // 2. token 成本异常：单次 > 12000（AI 应用按 token 计费）
            if (t.totalTokens > 12000) {
                Anomaly a = base(t, "token_spike", "warning");
                a.spanName = "trace";
                a.metricValue = t.totalTokens;
                a.thresholdValue = 12000;
                a.detail = "token " + t.totalTokens + " 超过成本阈值 12000";
                a.fingerprint = "token_spike:" + t.id + ":trace";
                out.collect(a);
            }

            // 3. 重试风暴：单次工具调用 >= 4
            if (t.toolCallCount >= 4) {
                Anomaly a = base(t, "retry_storm", "critical");
                a.spanName = "tool_execute";
                a.metricValue = t.toolCallCount;
                a.thresholdValue = 3.0;
                a.detail = "单次提问工具调用 " + t.toolCallCount + " 次，疑似重试风暴";
                a.fingerprint = "retry_storm:" + t.id + ":tool_execute";
                out.collect(a);
            }

            // 4. 质量异常：失败 或 无输出，自动入 BadCase
            if ("failed".equalsIgnoreCase(t.status) || t.totalTokens <= t.outputTokens) {
                Anomaly a = base(t, "quality", "critical");
                a.spanName = "reply";
                a.metricValue = 1.0;
                a.thresholdValue = 0.0;
                a.detail = "调用失败或空回复: " + (t.errorMessage == null ? "" : t.errorMessage);
                a.fingerprint = "quality:" + t.id + ":reply";
                a.toBadCase = true;
                out.collect(a);
            }
        }

        private static Anomaly base(TraceEvent t, String type, String severity) {
            Anomaly a = new Anomaly();
            a.type = type;
            a.severity = severity;
            a.sessionId = t.sessionId;
            a.traceId = t.id;
            a.requestId = t.requestId;
            a.userId = t.userId;
            a.agentId = t.agentId;
            return a;
        }

        private static Long num(JsonNode n, String k) {
            JsonNode v = n.get(k);
            return (v == null || v.isNull()) ? null : v.asLong();
        }

        private static String text(JsonNode n, String k) {
            JsonNode v = n.get(k);
            return (v == null || v.isNull()) ? null : v.asText();
        }
    }

    /** JDBC 写库：幂等（按 fingerprint 存在则跳过）+ quality 自动入 BadCase。 */
    public static class JdbcAnomalySink extends RichFlatMapFunction<Anomaly, Anomaly> {
        private final String url, user, pass;
        private transient Connection conn;
        private transient PreparedStatement existsAnomaly, insertAnomaly, insertBadCase, existsBadCase;
        private final AtomicLong idGen = new AtomicLong(System.currentTimeMillis() << 20);

        public JdbcAnomalySink(String url, String user, String pass) {
            this.url = url;
            this.user = user;
            this.pass = pass;
        }

        @Override
        public void open(Configuration parameters) throws Exception {
            Class.forName("org.postgresql.Driver");
            conn = DriverManager.getConnection(url, user, pass);
            conn.setAutoCommit(false);
            existsAnomaly = conn.prepareStatement(
                    "SELECT 1 FROM obs_anomaly_event WHERE fingerprint = ? LIMIT 1");
            insertAnomaly = conn.prepareStatement(
                    "INSERT INTO obs_anomaly_event (id, anomaly_type, severity, session_id, trace_id, request_id, " +
                    "user_id, agent_id, span_name, metric_value, threshold_value, detail, fingerprint, status, source) " +
                    "VALUES (?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,'OPEN','FLINK')");
            existsBadCase = conn.prepareStatement(
                    "SELECT 1 FROM eval_bad_case WHERE fingerprint = ? LIMIT 1");
            insertBadCase = conn.prepareStatement(
                    "INSERT INTO eval_bad_case (id, source, anomaly_id, session_id, trace_id, request_id, user_id, " +
                    "agent_id, reason, severity, status, fingerprint, tags) " +
                    "VALUES (?, 'FLINK', ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, '{}'::jsonb)");
        }

        @Override
        public void flatMap(Anomaly a, Collector<Anomaly> out) {
            try {
                Long anomalyId = null;
                if (exists(a.fingerprint, existsAnomaly)) {
                    return; // 幂等：已存在跳过
                }
                anomalyId = idGen.incrementAndGet();
                insertAnomaly.setLong(1, anomalyId);
                insertAnomaly.setString(2, a.type);
                insertAnomaly.setString(3, a.severity);
                setLong(insertAnomaly, 4, a.sessionId);
                setLong(insertAnomaly, 5, a.traceId);
                insertAnomaly.setString(6, a.requestId);
                setLong(insertAnomaly, 7, a.userId);
                setLong(insertAnomaly, 8, a.agentId);
                insertAnomaly.setString(9, a.spanName);
                insertAnomaly.setDouble(10, a.metricValue);
                insertAnomaly.setDouble(11, a.thresholdValue);
                insertAnomaly.setString(12, "{\"detail\":\"" + escape(a.detail) + "\",\"metric\":" + a.metricValue + "}");
                insertAnomaly.setString(13, a.fingerprint);
                insertAnomaly.executeUpdate();

                if (a.toBadCase && !exists(a.fingerprint, existsBadCase)) {
                    insertBadCase.setLong(1, idGen.incrementAndGet());
                    insertBadCase.setLong(2, anomalyId);
                    setLong(insertBadCase, 3, a.sessionId);
                    setLong(insertBadCase, 4, a.traceId);
                    insertBadCase.setString(5, a.requestId);
                    setLong(insertBadCase, 6, a.userId);
                    setLong(insertBadCase, 7, a.agentId);
                    insertBadCase.setString(8, a.detail);
                    insertBadCase.setString(9, a.severity);
                    insertBadCase.setString(10, a.fingerprint);
                    insertBadCase.executeUpdate();
                }
                conn.commit();
            } catch (Exception e) {
                try { conn.rollback(); } catch (Exception ignored) {}
                System.err.println("[Flink] 写异常入库失败: " + e.getMessage());
            }
        }

        private boolean exists(String fingerprint, PreparedStatement ps) throws SQLException {
            if (fingerprint == null) return false;
            ps.setString(1, fingerprint);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }

        private static void setLong(PreparedStatement ps, int idx, Long v) throws SQLException {
            if (v == null) ps.setNull(idx, Types.BIGINT); else ps.setLong(idx, v);
        }

        private static String escape(String s) {
            return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
        }

        @Override
        public void close() throws Exception {
            if (existsAnomaly != null) existsAnomaly.close();
            if (insertAnomaly != null) insertAnomaly.close();
            if (existsBadCase != null) existsBadCase.close();
            if (insertBadCase != null) insertBadCase.close();
            if (conn != null) conn.close();
        }
    }
}
