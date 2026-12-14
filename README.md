<p align="center">
  <img src="docs/assets/lightbot-logo-single.png" alt="LightBot" width="160">
</p>

<h1 align="center">LightBot</h1>

<p align="center">
  <strong>面向 Java 团队的 AI Agent 应用开发平台</strong>
</p>

<p align="center">
  用 Agent、Workflow、RAG 与工具生态，把 AI 能力做成可交付、可治理的应用。
</p>

<p align="center">
  <a href="QUICKSTART.md">快速启动</a> ·
  <a href="docs/deployment.md">部署指南</a> ·
  <a href="docs/architecture/module-boundaries.md">模块边界</a> ·
  <a href="sql/README.md">数据库与迁移</a> ·
  <a href="ROADMAP.md">Roadmap</a> ·
  <a href="LICENSE">Apache-2.0</a>
</p>

---

## 项目定位

LightBot 是一个 Java First 的 AI Agent 平台，服务于需要将大模型能力接入现有业务、并持续运营 AI 应用的团队。它不是单一聊天界面，也不要求一开始就采用复杂的分布式架构：项目以 Spring Boot 单体部署为起点，以清晰的 Maven 模块边界承载后续演进。

适用场景包括智能客服、企业知识问答、流程自动化、内部研发助手，以及需要工具调用、工作流编排和运行治理的 AI 应用。

## 项目演示

| 平台概览 | Agent 配置与版本 |
| :---: | :---: |
| <img src="docs/assets/screenshots/01-landing.png" alt="LightBot 平台概览" width="100%"> | <img src="docs/assets/screenshots/02-agents.png" alt="Agent 配置与版本" width="100%"> |

| Agent 流式对话 | Workflow 可视化编排 |
| :---: | :---: |
| <img src="docs/assets/screenshots/03-chat.png" alt="Agent 流式对话与深度思考" width="100%"> | <img src="docs/assets/screenshots/04-workflow.png" alt="Workflow DAG 画布" width="100%"> |

| 知识库 | RAG 评估 |
| :---: | :---: |
| <img src="docs/assets/screenshots/05-knowledge.png" alt="知识库文档管理" width="100%"> | <img src="docs/assets/screenshots/06-eval.png" alt="RAG 评估" width="100%"> |

| Agent / Skill 评测与质量治理 | 扩展（Skill / MCP / SubAgent） |
| :---: | :---: |
| <img src="docs/assets/screenshots/07-eval-agent.png" alt="Agent 评测与质量治理" width="100%"> | <img src="docs/assets/screenshots/08-extensions.png" alt="扩展管理" width="100%"> |

| 工具管理 | Prompt 管理 |
| :---: | :---: |
| <img src="docs/assets/screenshots/09-tools.png" alt="工具管理" width="100%"> | <img src="docs/assets/screenshots/10-prompts.png" alt="Prompt 管理" width="100%"> |

| 可观测性 Trace | Dashboard |
| :---: | :---: |
| <img src="docs/assets/screenshots/11-observability.png" alt="可观测性 Trace 与指标" width="100%"> | <img src="docs/assets/screenshots/12-dashboard.png" alt="Dashboard" width="100%"> |

## 核心能力

| 能力域 | 说明 |
| --- | --- |
| Agent 与对话 | Agent 创建、配置与版本管理；SSE 流式对话、会话管理、长期记忆、附件与资源提及（@）；多轮 Tool / Skill / SubAgent 调用。 |
| Workflow 编排 | 可视化 DAG；条件、分类、检索、工具、脚本、人工确认、嵌套子工作流；节点超时/重试、调试、回放与测试历史；支持 Dify 工作流 YAML 导入与导出。 |
| 知识库与 RAG | 文档解析、OCR、分块、向量/关键词检索、Rerank、问答对、检索测试；可连接 Dify Dataset 作为只读知识源。 |
| 知识图谱 | 实体/关系抽取、图构建与可视化；图谱检索（含全局图谱视图），与向量检索互补。 |
| 工具 | 内置工具与 API 工具、JSON Schema 入参、调用记录与按用户/工具维度限流。 |
| 扩展能力 | MCP（stdio / SSE / Streamable HTTP）、Skill（ZIP 导入 / 远程安装）、SubAgent 协作与并行委派。 |
| 模型管理 | OpenAI 兼容、DashScope 等提供商接入；连通性测试、动态模型路由、模型能力与默认模型管理。 |
| Prompt 工程 | Prompt 模板、变量、版本管理；Playground 调试与参数配置。 |
| 评测 | 评测集与版本、评估器、实验与结果对比；知识库侧 RAG Benchmark 与评测报告。 |
| 可观测性 | LLM Trace、工作流与工具调用链路、实时日志、Token 用量统计。 |
| 任务中心 | Redis Stream 任务队列；进度追踪、取消、重试/延迟、死信与僵尸任务扫描。 |
| Dashboard | 平台资源与运行指标聚合（Agent、知识库、任务、调用量等）。 |
| 个人中心 | 个人资料与偏好、会话导出；角色权限、API Key 作用域与Token配额。 |

## 数据飞轮

LightBot 内置一套「数据飞轮」机制，让 Agent 质量**越用越好**：线上真实产生的 Trace、反馈与异常持续回流，经评估诊断与质量治理，反哺 Agent / Prompt / Skill / Workflow 的迭代，形成自增强闭环。

```mermaid
flowchart LR
    A["① 采集 Collect<br/>统一 Trace · 反馈 · 隐式信号"] --> B["② 沉淀 Distill<br/>反馈/异常 → BadCase → 黄金集"]
    B --> C["③ 评估 Evaluate<br/>LLM-as-judge · 五层指标"]
    C --> D["④ 治理 Govern<br/>Judge 复核 · 黄金集质量治理"]
    D --> E["⑤ 优化 Optimize<br/>Agent/Prompt/Skill/Workflow 版本迭代"]
    E --> F["⑥ 回归 Regress<br/>发布自动回归 · 门禁判定"]
    F -.数据回流.-> A
```

- **采集**：Chat 与 Workflow 统一写入 `llm_trace`；显式反馈（点赞踩 + 原因）+ 四类隐式信号（重试 / 中断 / 连续追问 / 采纳）。
- **沉淀**：反馈与可观测异常回流为 BadCase，一键转黄金集条目（指纹去重），让坏 case 变成资产。
- **评估**：三套黄金集（能力集 / 回归集 / 红线集）+ LLM-as-judge，产出结果 / 过程 / 效率 / 风险 / 成本五层指标。
- **治理**：Judge 抽样人工复核（一致性指标）+ 黄金集难度 / 质量分层与覆盖度统计。
- **优化**：基于评估结论迭代版本，发布新版本可回溯。
- **回归**：发布时自动跑回归集、对比基线、门禁判定（PASS / FAIL / REVIEW）。

完整方案与设计见[数据飞轮全景](docs/数据飞轮.md)。

## 六大应用场景

LightBot 用「Workflow DAG + RAG + 工具」三种积木，把六类真实业务需求编排成了可运行的 Agent 应用。这六个场景已作为内置工作流落地（节点与边均已配置，外部业务系统用 `script` 节点 mock 模拟），可在「工作流」页导入、查看画布与调试。

| # | 场景 | 编排特征 | 规模 |
|---|---|---|---|
| 1 | IT 运维智能故障诊断 | 多跳 RAG + 工具取证 + 证据链 | 9 节点 / 8 边 |
| 2 | 保险理赔智能审核 | 规则检索 + 条件分支 + 立案 | 11 节点 / 12 边 |
| 3 | 投研报告生成 | 三路检索 + 合规 + 报告 | 10 节点 / 9 边 |
| 4 | 电商智能客服 | 政策检索 + 分支 + 行动闭环 | 10 节点 / 11 边 |
| 5 | 合同智能审查 | 拆分条款 + LOOP 逐条循环 | 13 节点 / 12 边 |
| 6 | 医疗辅助问答 | 置信度闸门 + 主动拒答 | 9 节点 / 10 边 |

### 场景 1：IT 运维智能故障诊断（多跳 RAG + 工具取证）

**使用示例**：向 Agent 描述一个故障现象，如「订单服务 P99 飙到 5 秒」，它按「多跳检索 → 工具取证 → 证据链诊断」的流程定位根因。

1. **检索相似案例**：先召回历史相似故障；
2. **判断故障类别**：LLM 结合案例把故障归为「资源 / 代码 / 依赖」三类之一；
3. **取证**：调用监控脚本（mock）拉取 CPU、错误率等指标作为证据；
4. **按类别检索 SOP**：根据判定的类别二次检索排查手册；
5. **生成诊断报告**：综合证据与 SOP 输出根因判断与处置步骤。

```mermaid
flowchart LR
    A["输入 故障描述"] --> B["检索 相似案例"]
    B --> C["LLM 判断故障类别"]
    C --> D["查监控日志(mock)"]
    D --> E["按类别检索排查SOP"]
    E --> F["LLM 生成诊断报告"]
    F --> G["输出 报告"]
```

![场景 1 IT 运维智能故障诊断 · Workflow 编排画布](docs/assets/screenshots/scenario-01-ops.png)

> 该场景已完成端到端实测：9 个节点全部执行成功，输出一份含证据链的完整诊断报告，验证了「多跳检索 + 工具取证 + 推理」的组合链路。

### 场景 2：保险理赔智能审核（规则检索 + 条件分支）

**使用示例**：描述一个理赔申请，如「住院花费 2 万，投保了医疗险」，Agent 检索保单条款后预审，再按结论分流。

1. **检索保单条款**：召回保障范围与理赔规则；
2. **理赔预审**：LLM 判断材料是否齐全、是否在保障范围，仅输出「符合 / 不符合」+ 一句话理由；
3. **条件分支**：符合 → 调用理赔系统立案（mock）返回立案回执；不符合 → 驳回并提示补件；其它 → 默认回复。

```mermaid
flowchart TD
    A["输入 理赔申请"] --> B["检索 保单条款"]
    B --> C["LLM 理赔预审"]
    C --> D{"是否符合条件"}
    D -->|符合| E["理赔系统立案(mock)"]
    E --> F["输出 立案回执"]
    D -->|不符合| G["输出 驳回补件"]
    D -->|默认| H["输出 默认回复"]
```

![场景 2 保险理赔智能审核 · Workflow 编排画布](docs/assets/screenshots/scenario-02-insurance.png)

### 场景 3：投研报告生成（三路检索 + 合规 + 报告）

**使用示例**：输入一个公司或行业，如「某新能源车企」，Agent 汇聚财务、行业、舆情三路信息生成结构化投研报告。

1. **三路检索**：财务数据、行业研报、新闻舆情（并行语义，受检索引擎单出边约束当前按串行编排）；
2. **汇总**：把三路结果合并为统一上下文；
3. **合规检索**：召回研报措辞的合规与风险提示要求；
4. **生成报告**：LLM 按「概况 / 财务 / 行业 / 风险提示」结构输出。

```mermaid
flowchart LR
    A["输入 研究标的"] --> B["检索 财务数据"]
    B --> C["检索 行业研报"]
    C --> D["检索 新闻舆情"]
    D --> E["汇总三路检索"]
    E --> F["检索 合规清单"]
    F --> G["LLM 生成投研报告"]
    G --> H["输出 报告"]
```

![场景 3 投研报告生成 · Workflow 编排画布](docs/assets/screenshots/scenario-03-research.png)

### 场景 4：电商智能客服（政策检索 + 行动闭环）

**使用示例**：描述一个售后诉求，如「收到的商品想退货」，Agent 检索政策、判断并直接触发售后动作。

1. **检索售后政策**：召回退货退款规则；
2. **判断**：LLM 判断请求是否符合退货条件；
3. **分支行动**：符合 → 调用退款/物流接口（mock）生成退货单；不符合 → 说明政策并转人工；其它 → 默认回复。

```mermaid
flowchart TD
    A["输入 客服请求"] --> B["检索 售后政策"]
    B --> C["LLM 判断是否可退货"]
    C --> D{"是否满足退货"}
    D -->|符合| E["退款/物流接口(mock)"]
    E --> F["输出 退货受理"]
    D -->|不符合| G["输出 政策说明"]
    D -->|默认| H["输出 默认回复"]
```

![场景 4 电商智能客服 · Workflow 编排画布](docs/assets/screenshots/scenario-04-ecommerce.png)

### 场景 5：合同智能审查（拆分条款 + LOOP 逐条循环）

**使用示例**：粘贴一段合同条款，Agent 拆出单条后进入 LOOP 逐条审查，最后汇总审查意见。

1. **检索合同范本**：召回标准范本与常见条款；
2. **拆分条款**：按分号/换行把合同切成单条；
3. **逐条循环**：LOOP 内对每条条款检索相关法规、LLM 判风险等级（高/中/低）并给建议；
4. **汇总**：合并所有条款的审查意见，输出审查报告。

```mermaid
flowchart TD
    A["输入 合同文本"] --> B["检索 合同范本"]
    B --> C["拆分条款(mock)"]
    C --> D["LOOP 逐条审查"]
    D --> E["循环内 检索法规"]
    E --> F["循环内 LLM 审查单条"]
    F --> G["格式化结果"]
    G --> D
    D --> H["汇总审查意见"]
    H --> I["输出 审查意见"]
```

![场景 5 合同智能审查 · Workflow 编排画布](docs/assets/screenshots/scenario-05-contract.png)

### 场景 6：医疗辅助问答（置信度闸门 + 主动拒答）

**使用示例**：提出一个健康咨询问题，Agent 先评估知识覆盖度，覆盖不足时主动拒答，守住安全红线。

1. **检索医学知识库**：召回症状 / 药品 / 禁忌相关知识；
2. **置信度闸门**：根据检索覆盖度评估置信等级（高/中/低）；
3. **条件分支**：高置信 → 基于知识作答并附就医提示与免责声明；低置信 → 主动拒答并建议就医。

```mermaid
flowchart TD
    A["输入 健康咨询"] --> B["检索 医学知识库"]
    B --> C["置信度闸门(mock)"]
    C --> D{"知识覆盖度"}
    D -->|高置信| E["LLM 基于知识作答"]
    E --> F["输出 回答+免责声明"]
    D -->|低置信| G["输出 主动拒答"]
    D -->|默认| E
```

![场景 6 医疗辅助问答 · Workflow 编排画布](docs/assets/screenshots/scenario-06-medical.png)

### 场景背后的共同规律

六个场景抽象下来，本质是**三类节点围绕 RAG 协同**：

| 节点类型 | 职责 | 场景中的体现 |
|---|---|---|
| **RAG 节点** | 提供事实依据 | 检索案例 / SOP / 条款 / 法规 / 医学知识 |
| **Agent（LLM）节点** | 判断、推理、生成 | 故障分类 / 理赔预审 / 投研报告 / 条款审查 / 医疗作答 |
| **工具节点（script / API）** | 执行动作或对接外部系统 | 查监控 / 立案 / 退款 / 拆分条款 / 置信度闸门 |

> 说明：场景里的外部业务系统（监控、理赔、退款、财报等）当前用 `script` 节点 mock 模拟，以跑通端到端链路；接入真实系统时，只需把这些 mock 节点替换为 `API` 工具节点即可。

## 技术栈

| 层级 | 技术选型 |
| --- | --- |
| 后端 | Java 17、Spring Boot 3.3.6、Spring AI 1.1.8、MyBatis-Plus 3.5.9 |
| 前端 | Vue 3、Vite、Ant Design Vue、Vue Flow、Pinia、pnpm |
| 数据与存储 | PostgreSQL 15 + pgvector、Redis 7、MinIO、Milvus、Neo4j |
| 协议与治理 | SSE、MCP、Sa-Token、SpringDoc OpenAPI、Redis Stream |

## 架构与模块

```text
Vue 3 + Ant Design Vue
        │ HTTP / SSE
        ▼
lightbot-server        HTTP 入口、配置、拦截器
        ▼
lightbot-agent         Agent / Chat 运行时
        ▼
lightbot-workflow      Workflow DSL、图校验、节点处理
        ▼
lightbot-tool          Tool / MCP / Skill / SubAgent
        ▼
lightbot-knowledge     RAG、文档、图谱、评测
        ▼
lightbot-ai            模型工厂、Prompt、LLM Trace
        ▼
lightbot-platform      用户、任务、系统配置、API Key、Dashboard
        ▼
lightbot-framework → lightbot-common
```

依赖方向固定为 `common → framework → platform → ai → knowledge → tool → workflow → agent → server`。下层不依赖上层；跨模块能力通过接口或 Port 暴露，详见[模块边界说明](docs/architecture/module-boundaries.md)。

## 快速启动

开发环境最少需要 JDK 17、Maven 3.9+、Node.js 20+、pnpm、PostgreSQL 15（含 pgvector）、Redis 7，以及一个可用的模型 API Key。

```bash
# 1. 初始化全新数据库（会创建 lightbot 数据库）
psql -v ON_ERROR_STOP=1 -U postgres -h localhost -f sql/2026-07-28-init.sql
# 2. 写入预制数据
psql -v ON_ERROR_STOP=1 -U postgres -h localhost -d lightbot -f sql/insert-sql.sql

# 3. 配置模型密钥（PowerShell 示例）
$env:DASHSCOPE_API_KEY = "sk-xxx"

# 4. 启动后端（仓库根目录）
mvn -pl lightbot-server -am spring-boot:run

# 5. 启动前端（另开终端）
cd lightbot-ui
pnpm install
pnpm dev
```

- 前端：<http://localhost:5173>
- 后端：<http://localhost:8081>
- OpenAPI：<http://localhost:8081/swagger-ui.html>

完整的本机配置、中间件可用范围、首次使用和排障说明见[快速启动](QUICKSTART.md)；生产环境请使用[部署指南](docs/deployment.md)。

## 数据库与升级

- 全新安装依次执行 `sql/2026-07-28-init.sql`（DDL）与 `sql/insert-sql.sql`（预制数据）。
- 已部署环境只按日期顺序执行尚未应用的增量迁移，**不要**重跑基线 init。
- 基线固定两个 SQL：带日期的全量 DDL，以及 `insert-sql.sql`。

详情见[SQL 迁移说明](sql/README.md)与[SQL 模块索引](sql/module-index.md)。

## 项目愿景

LightBot 希望成为 Java 团队构建 AI 应用的可靠底座：让模型、知识、工具与流程能够在同一平台中组合，同时让权限、成本、运行状态和后续演进保持可控。我们优先保证业务落地的简单性，再随着真实的容量与组织需求演进架构。

## 参与贡献

提交前请确认模块依赖方向、SQL 迁移命名和文档链接均符合约定。版本发布流程见[发布清单](docs/RELEASE.md)，后续计划见[Roadmap](ROADMAP.md)。

## License

本项目采用 [Apache License 2.0](LICENSE) 开源。

## 关注我

了解本项目设计思路、更多信息等，欢迎关注作者的公众号：正在绘制中 

<p align="center">
  <img src="docs/assets/wechat-official-account.png" alt="LightBot 公众号" width="260">
</p>

