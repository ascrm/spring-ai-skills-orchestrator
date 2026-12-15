package com.skills.orchestrator.metrics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 线程安全的 SSE 轨迹发射器，保证并行虚拟线程 Subagent 并发上报事件时不发生流写入竞争。
 */
public class TraceEmitter {

    private static final Logger log = LoggerFactory.getLogger(TraceEmitter.class);

    private final String runId;
    private final SseEmitter sseEmitter;
    private final List<TraceEvent> events = new CopyOnWriteArrayList<>();
    private volatile boolean closed = false;

    public TraceEmitter(String runId, SseEmitter sseEmitter) {
        this.runId = runId;
        this.sseEmitter = sseEmitter;
        this.sseEmitter.onCompletion(() -> this.closed = true);
        this.sseEmitter.onTimeout(() -> this.closed = true);
        this.sseEmitter.onError(ex -> this.closed = true);
    }

    public void emitMain(String type, String title, Map<String, Object> payload) {
        emit("MAIN", "main-orchestrator", type, title, payload);
    }

    public void emitSubagent(String subagentId, String type, String title, Map<String, Object> payload) {
        emit("SUBAGENT", subagentId, type, title, payload);
    }

    public synchronized void emit(String agentType, String agentId, String type, String title, Map<String, Object> payload) {
        TraceEvent event = TraceEvent.of(runId, agentType, agentId, type, title, payload);
        events.add(event);
        if (closed) {
            return;
        }
        try {
            sseEmitter.send(SseEmitter.event()
                    .id(event.id())
                    .name("trace")
                    .data(event, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ex) {
            closed = true;
            log.debug("SSE emitter closed for run {}: {}", runId, ex.getMessage());
        }
    }

    public synchronized void complete() {
        if (!closed) {
            closed = true;
            try {
                sseEmitter.complete();
            } catch (IllegalStateException ignored) {
            }
        }
    }

    public List<TraceEvent> getEvents() {
        return List.copyOf(events);
    }
}
