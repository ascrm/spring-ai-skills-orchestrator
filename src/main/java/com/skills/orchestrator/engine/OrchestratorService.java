package com.skills.orchestrator.engine;

import com.skills.orchestrator.metrics.RunMetrics;
import com.skills.orchestrator.metrics.TraceEmitter;
import com.skills.orchestrator.session.SessionContext;
import com.skills.orchestrator.session.SessionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.UUID;

/**
 * 编排服务门面：管理单次运行的生命周期、指标归档与 SSE 异常收敛。
 */
@Service
public class OrchestratorService {

    private static final Logger log = LoggerFactory.getLogger(OrchestratorService.class);

    private final SessionStore sessionStore;
    private final AgentExecutionLoop executionLoop;

    public OrchestratorService(SessionStore sessionStore, AgentExecutionLoop executionLoop) {
        this.sessionStore = sessionStore;
        this.executionLoop = executionLoop;
    }

    public void runStream(String sessionId, String userMessage, ExecutionMode mode, SseEmitter sseEmitter) {
        String runId = "run-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionMode effectiveMode = mode == null ? ExecutionMode.ORCHESTRATED : mode;
        SessionContext session = sessionStore.getOrCreate(sessionId);
        TraceEmitter emitter = new TraceEmitter(runId, sseEmitter);
        RunMetrics.Tracker tracker = new RunMetrics.Tracker(runId, effectiveMode.name(), userMessage);

        try {
            emitter.emitMain("RUN_STARTED", "开始故障诊断任务", Map.of(
                    "sessionId", session.getSessionId(),
                    "runId", runId,
                    "mode", effectiveMode.name(),
                    "userQuery", userMessage
            ));

            executionLoop.execute(session, userMessage, effectiveMode, emitter, tracker);

            RunMetrics metrics = tracker.build();
            session.recordRun(metrics);

            emitter.emitMain("METRICS_UPDATED", "完成 Token 与性能指标统计", Map.of(
                    "metrics", metrics
            ));
        } catch (Exception ex) {
            log.error("Orchestration run [{}] failed: {}", runId, ex.getMessage(), ex);
            emitter.emitMain("ERROR", "编排执行异常", Map.of(
                    "message", ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()
            ));
        } finally {
            emitter.complete();
        }
    }
}
