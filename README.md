# spring-ai-skills-orchestrator

> 纯 Java 复现 Agent Skills 核心调度机制——**三层渐进式披露（Progressive Disclosure）** 与 **无状态子智能体上下文隔离（Subagent Isolation）**，基于 Java 21 + Spring Boot 3.4 + Spring AI 1.0 GA 构建。

---

## 为什么做这个项目（Context Engineering 实战）

在生产级 Agent 工程中，随着业务技能（Skill）与工具（Tool）数量增多，传统的 **“全量预注入（Naive Baseline）”** 会引发两个致命问题：

1. **初始上下文膨胀**：启动时把所有 Skill 的长篇 SOP 和几十个 `@Tool` 的 JSON Schema 全部塞进 System Prompt，消耗大量首轮 Token 且稀释模型注意力。
2. **上下文腐化（Context Rot）**：排查一次线上故障往往要捞取上百行日志、异常堆栈、慢 SQL 与 Thread Dump。这些高噪声中间结果如果全部堆在主控上下文，会迅速拉高后续每一轮的推理成本并导致模型幻觉或偏离主目标。

本项目用纯 Java 手写 ReAct 编排引擎（关闭 Spring AI 的自动工具托管 `internalToolExecutionEnabled(false)`），完整实现了 **L1 → L2+Tools → L3 渐进式披露** 与 **Java 21 虚拟线程并行 Subagent 隔离**，并内置“生产支付回调 504 雪崩”仿真排障环境与实时 SSE 可观测台，支持一键 A/B 对比真实 Token 消耗。

---

## 核心架构

```mermaid
flowchart TD
    User["用户提问 / 多轮追问"] --> MainLoop["Main Agent ReAct Loop\n(internalToolExecutionEnabled = false)"]
    MainLoop -->|"L1 启动仅加载: 6个Skill摘要 + 3个元工具\n(节省 80%+ 初始 Token)"| LLM1["主控模型 (MAIN_MODEL)"]

    LLM1 -->|"轻量/单步任务: activate_skill"| HotMount["动态加载 L2 SOP\n并热挂载专属 @Tool 到 activeTools"]
    HotMount --> MainLoop

    LLM1 -->|"按需查阅: read_skill_reference"| L3Doc["懒加载 L3 检查清单/手册"]
    L3Doc --> MainLoop

    LLM1 -->|"高噪声/并行子任务: delegate_subagent (支持同轮 Fan-out)"| VT["Java 21 虚拟线程并行扇出"]
    VT --> Sub1["Subagent 1 (独立无状态上下文)\n仅注入 log-investigation SOP + 专属工具"]
    VT --> Sub2["Subagent 2 (独立无状态上下文)\n仅注入 slow-sql-analyzer SOP + 专属工具"]
    VT --> Sub3["Subagent 3 (独立无状态上下文)\n仅注入 jvm-thread-analyzer SOP + 专属工具"]

    Sub1 -->|"仅返回压缩后 SubagentResult JSON"| MainLoop
    Sub2 -->|"仅返回压缩后 SubagentResult JSON"| MainLoop
    Sub3 -->|"仅返回压缩后 SubagentResult JSON"| MainLoop

    MainLoop -->|"SSE 实时轨迹 + jtokkit 精确统计"| UI["可观测对比工作台 (A/B 对比 + 轨迹树)"]
```

---

## 关键实现与源码索引

| 核心机制 | 源码位置 | 实现亮点 |
| --- | --- | --- |
| **三层技能解析与热加载** | [SkillRegistry.java](file:///src/main/java/com/skills/orchestrator/skill/SkillRegistry.java)<br>[SkillParser.java](file:///src/main/java/com/skills/orchestrator/skill/SkillParser.java) | 解析 `SKILL.md` YAML Frontmatter（`name`、`description`、`allowed-tools`、`references`），支持 `classpath:skills/` 与外部目录热重载。 |
| **最小权限 `@Tool` 绑定** | [SkillToolBinder.java](file:///src/main/java/com/skills/orchestrator/skill/SkillToolBinder.java)<br>[SkillToolset.java](file:///src/main/java/com/skills/orchestrator/config/SkillToolset.java) | 自动扫描 `@SkillToolset` Bean 并通过 `MethodToolCallbackProvider` 提取 Spring AI `ToolCallback`，按 `allowed-tools` 隔离绑定。 |
| **手写 ReAct 循环与 Tool 热挂载** | [AgentExecutionLoop.java](file:///src/main/java/com/skills/orchestrator/engine/AgentExecutionLoop.java) | 显式设置 `internalToolExecutionEnabled(false)` 接管每一轮 `ToolCall`，执行 `activate_skill` 后当场将新工具注入下一轮 `OpenAiChatOptions`。 |
| **虚拟线程并行 Subagent 隔离** | [SubagentExecutor.java](file:///src/main/java/com/skills/orchestrator/engine/SubagentExecutor.java) | 每个 Subagent 拥有独立 `List<Message>`，剥离 `delegate_subagent`（depth=1 防递归护栏），执行完仅返回压缩后的结构化 `SubagentResult`。 |
| **jtokkit 量化与 A/B 基线对照** | [TokenEstimator.java](file:///src/main/java/com/skills/orchestrator/metrics/TokenEstimator.java)<br>[RunMetrics.java](file:///src/main/java/com/skills/orchestrator/metrics/RunMetrics.java) | 使用 `cl100k_base` 精确统计初始节省率与 Subagent 上下文压缩率，并支持同会话切换 `ORCHESTRATED` / `NAIVE_BASELINE` 实测对照。 |
| **并发安全 SSE 轨迹流** | [TraceEmitter.java](file:///src/main/java/com/skills/orchestrator/metrics/TraceEmitter.java) | 同步保护多虚拟线程并发推送 `trace` 事件，驱动前端实时渲染主控轮次与 Subagent 隔离沙箱卡片。 |

---

## 内置生产故障演示场景（6 大 Skill 闭环）

内置真实感极强的 **「2026-12-15 14:20 支付回调接口 504 雪崩」** 仿真数据集（日志、Java 源码、MySQL 慢查询、EXPLAIN、JVM Thread Dump、HikariCP 指标、Git Commit Diff 与发布依赖）：

1. `log-investigation`：检索 `gateway` / `payment-service` / `order-service` 日志，还原时间线与重试风暴。
2. `exception-diagnosis`：提取 `CannotCreateTransactionException` → `SQLTransientConnectionException` 异常链并定位 `PaymentCallbackService.java` 问题行号。
3. `slow-sql-analyzer`：识别 `payment_orders` 按 `merchant_order_no` 更新触发 184 万行全表扫描（`type=ALL`）。
4. `jvm-thread-analyzer`：从 Thread Dump 区分 20 个阻塞在外部风控 HTTP 的“罪魁线程”与 45 个排队等 HikariCP 连接的“受害线程”。
5. `code-fix-advisor`：检查 Commit `9f3a2c1` Diff，输出事务拆解、短超时配置与在线加索引修复补丁。
6. `rollback-assessor`：评估 `v2.18.4` 无 DDL 变更、向后兼容，给出分钟级回滚止血决策。

---

## 快速启动（前后端分离）

### 环境要求
- **JDK 21+** & **Maven 3.9+**（后端服务，默认端口 `8080`）
- **Node.js 20+** & **npm**（前端控制台 `frontend/`，React 19 + TypeScript + Vite + Tailwind CSS，默认端口 `5173`）
- 任意兼容 OpenAI 协议的模型 API Key（默认配置在 `src/main/resources/application-local.yml`，已被 `.gitignore` 排除）

### 1. 启动后端服务
在 `src/main/resources/application-local.yml` 中填入你的 `api-key` 后，通过 IDEA 直接运行 [SkillsOrchestratorApplication.java](file:///src/main/java/com/skills/orchestrator/SkillsOrchestratorApplication.java) 或使用 Maven 启动：

```powershell
mvn spring-boot:run
```

### 2. 启动前端控制台
```powershell
cd frontend
npm install
npm run dev
```

启动后浏览器打开：**http://localhost:5173**（Vite 已配置将 `/api` 代理到 `http://localhost:8080`，后端亦已配置 CORS）。

---

## 面试演示推荐路径

1. 打开页面后，点击 **Skill 目录** 标签，展示 6 个 Skill 在 L1 轻量摘要与全量注入之间的初始 Token 差值（**80%+ 初始节省**）。
2. 在 **渐进式编排** 模式下，点击 **场景 1（504 雪崩）** 发送：
   - 观察右侧 **执行轨迹** 出现 `PARALLEL_FANOUT` 虚拟线程并行扇出多个隔离 Subagent 卡片；
   - 展示 Subagent 内部消耗数千 Token 捞取日志/Dump 后，返回给主控的压缩 JSON 仅有 100~200 Tokens（**85%+ 噪声隔离压缩**）。
3. 切换到顶部 **全量注入基线** 模式，发送同一问题：
   - 打开 **A/B 对比** 标签页，直接对比两次真实运行的初始 Prompt Token 与主控总消耗差异。
4. 接着点击 **场景 3** 发起多轮追问，展示会话层仅保留压缩结论与已激活技能，不把子智能体原始噪声带入下一轮。
