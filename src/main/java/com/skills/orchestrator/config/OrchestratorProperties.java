package com.skills.orchestrator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 编排器核心配置属性，支持主/子智能体分层模型路由、轮次护栏与外部 Skill 热加载目录。
 */
@ConfigurationProperties(prefix = "orchestrator")
public record OrchestratorProperties(
        String mainModel,
        String subagentModel,
        double temperature,
        int maxMainTurns,
        int maxSubagentTurns,
        int subagentTimeoutSeconds,
        String externalSkillsDir,
        int maxSessions
) {
    public OrchestratorProperties {
        if (mainModel == null || mainModel.isBlank()) {
            mainModel = "gpt-4o-mini";
        }
        if (subagentModel == null || subagentModel.isBlank()) {
            subagentModel = mainModel;
        }
        if (maxMainTurns <= 0) {
            maxMainTurns = 10;
        }
        if (maxSubagentTurns <= 0) {
            maxSubagentTurns = 6;
        }
        if (subagentTimeoutSeconds <= 0) {
            subagentTimeoutSeconds = 90;
        }
        if (maxSessions <= 0) {
            maxSessions = 50;
        }
    }
}
