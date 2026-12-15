package com.skills.orchestrator.web;

import com.skills.orchestrator.engine.ExecutionMode;

/**
 * 聊天流式编排请求体。
 */
public record ChatStreamRequest(
        String sessionId,
        String message,
        ExecutionMode mode
) {
}
