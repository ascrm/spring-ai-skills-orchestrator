package com.skills.orchestrator.tools;

import com.skills.orchestrator.config.SkillToolset;
import org.springframework.ai.tool.annotation.Tool;

/**
 * 回滚与影响面评估技能专属工具集 (rollback-assessor)。
 */
@SkillToolset("rollback-assessor")
public class RollbackAssessorTools {

    private final IncidentFixtureLoader fixtureLoader;

    public RollbackAssessorTools(IncidentFixtureLoader fixtureLoader) {
        this.fixtureLoader = fixtureLoader;
    }

    @Tool(name = "get_service_dependencies", description = "获取 api-gateway、order-service、payment-service 及下游依赖拓扑、超时配置与故障影响面（Blast Radius）。")
    public String getServiceDependencies() {
        return fixtureLoader.readText("git/deployments.json");
    }

    @Tool(name = "get_recent_deployments", description = "获取最近发布记录、版本号、是否包含数据库 DDL 变更、向后兼容性与预计回滚耗时。")
    public String getRecentDeployments() {
        return fixtureLoader.readText("git/deployments.json");
    }
}
