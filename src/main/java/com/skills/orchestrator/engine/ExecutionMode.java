package com.skills.orchestrator.engine;

/**
 * 编排运行模式：渐进式按需披露编排 vs 全量注入基线对照。
 */
public enum ExecutionMode {
    ORCHESTRATED,
    NAIVE_BASELINE
}
