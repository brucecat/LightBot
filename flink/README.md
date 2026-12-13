# Flink 主动监控部署

## 职责边界

- LightBot 自建 `llm_trace` / `obs_anomaly_event` / `eval_bad_case` 负责承载和展示（自建方案，不接 LangFuse）。
- Span 埋点遵循 thread → trace → span 语义，标准化字段见 `LlmTraceSemantics`。
- Flink 只做实时流计算与主动发现：编排超时、重试风暴/循环、token 异常、质量异常。
- DAG 里的本地重试/超时是执行器兜底；Flink 是全局观测者，看趋势和聚合，两者不冲突。
- 两者写入同一张 `obs_anomaly_event`，用 `source` 区分（`FLINK` / `LOCAL`），前端统一展示。

## 作业实现

- `job/src/main/java/com/lightbot/flink/ObsAnomalyJob.java`：DataStream 作业。
  - Source：`FlinkKafkaConsumer` 读 `lightbot-trace-events`（latest-offset）。
  - 四类检测：timeout(>3s) / token_spike(>12000) / retry_storm(工具>=4) / quality(失败或空回复)。
  - Sink：JDBC 直写 PostgreSQL `obs_anomaly_event`；quality 类同时写 `eval_bad_case`，`source=FLINK`。
  - 幂等：按 `fingerprint`（类型:traceId:span）先查后插，重复跳过。
- 未走 SQL `http` connector 的原因：集群未安装该 connector，且远端 Flink 无法回调本地后端。直写数据库更稳。
- `obs-anomaly-detection.sql` 保留为等价的 SQL 版定义（供参考/未来装了 http connector 时用）。

## 前置

1. Kafka topic `lightbot-trace-events` 存在；后端 `TraceEventPublisher` 已发布 trace JSON。
2. Flink 集群（已在 `111.228.10.93:8081` 验证，Flink 1.14.5 / Java 8 / 1 TM / 1 slot）。
3. 后端已执行 `sql/2026-12-13-observability-monitor.sql`。

## 构建与部署（REST 提交，无需 SQL Gateway）

```bash
cd job
# 关键：远端 Flink 跑在 Java 8，必须用 release 8 交叉编译
mvn -q package -DskipTests

# 上传 fat jar（含 kafka connector + pg driver + jackson；flink 核心 provided）
JARID=$(curl -s -X POST -H "Expect:" \
  -F "jarfile=@target/lightbot-flink-job.jar" \
  http://111.228.10.93:8081/jars/upload \
  | python -c "import sys,json;print(json.load(sys.stdin)['filename'].split('/')[-1])")

# 提交作业（参数按顺序可覆盖默认值；此处用默认，连远端 PG）
curl -s -X POST "http://111.228.10.93:8081/jars/$JARID/run"
# 返回 {"jobid":"..."}

# 验证作业 RUNNING
curl -s http://111.228.10.93:8081/jobs | python -m json.tool
```

默认参数（main args 或 `-D` 覆盖）：
`bootstrap`=`111.228.10.93:9092`、`topic`=`lightbot-trace-events`、
`jdbc.url`=`jdbc:postgresql://111.228.10.93:5432/lightbot`、`user/pass`=`devflow/devflow`。

## Kafka 主机名坑（重要）

Broker 的 `advertised.listeners` 通告的是容器主机名 `kafka1:9092`。
- 同网络内（Flink 容器、后端远端部署）可正常解析。
- Windows 本地客户端需在 producer/consumer 配置加 `client.dns.lookup=use_all_dns_ips`，
  否则日志会刷 `Connection to node 1001 (kafka1/111.228.10.93:9092) could not be established`，
  表现为消息发不出去。`TraceEventPublisher` 已内置该配置。

## 兜底路径

未部署 Flink 或 Kafka 不可用时，后端 `ObsAnomalyDetector` 每 5 分钟直接扫描 `llm_trace`，
按同一套四类规则和 7 天滚动基线检测，结果 `source=LOCAL`，统一写入 `obs_anomaly_event`。
因此前端「主动监控 / BadCase」页在任何环境都能验证闭环。

## 防误报

- 分级：工程类异常（超时/重试/token）只告警不自动入 BadCase；质量类才自动入池。
- 去重：`fingerprint = 类型:traceId:span`，同指纹 OPEN 事件不重复写入。
- 采样与人工裁决：BadCase 需人工标注后才能进入黄金集，机器只发现信号不裁决质量。
