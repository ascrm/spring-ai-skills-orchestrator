package com.skills.orchestrator.metrics;

import java.util.Map;
import java.util.UUID;

/**
 * 执行轨迹实时事件，驱动前端观测树展示主控与子智能体的调度过程。
 */
public record TraceEvent(
        String id,
        long timestamp,
        String runId,
        String agentType,
        String agentId,
        String type,
        String title,
        Map<String, Object> payload
) {
    public static TraceEvent of(
            String runId,
            String agentType,
            String agentId,
            String type,
            String title,
            Map<String, Object> payload) {
        return new TraceEvent(
                UUID.randomUUID().toString().substring(0, 8),
                System.currentTimeMillis(),
                runId,
                agentType,
                agentId,
                type,
                title,
                payload == null ? Map.of() : payload
        );
    }
}
