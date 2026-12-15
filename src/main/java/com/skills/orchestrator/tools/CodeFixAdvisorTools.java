package com.skills.orchestrator.tools;

import com.skills.orchestrator.config.SkillToolset;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * 变更追溯与代码修复建议技能专属工具集 (code-fix-advisor)。
 */
@SkillToolset("code-fix-advisor")
public class CodeFixAdvisorTools {

    private final IncidentFixtureLoader fixtureLoader;

    public CodeFixAdvisorTools(IncidentFixtureLoader fixtureLoader) {
        this.fixtureLoader = fixtureLoader;
    }

    @Tool(name = "get_recent_commits", description = "获取故障窗口期前后的近期 Git 提交记录（Commit Hash、作者、提交时间、变更文件列表）。")
    public String getRecentCommits() {
        return fixtureLoader.readText("git/commits.json");
    }

    @Tool(name = "get_commit_diff", description = "根据 Commit Hash 查看具体的代码变更 Diff（当前收录 9f3a2c1 与 4e81d90）。")
    public String getCommitDiff(
            @ToolParam(description = "Commit Hash，例如 9f3a2c1 或 4e81d90") String commitHash) {
        String diffs = fixtureLoader.readText("git/commit-diffs.json");
        if (commitHash == null || commitHash.isBlank()) {
            return diffs;
        }
        String hash = commitHash.trim();
        if (!diffs.contains("\"" + hash + "\"")) {
            return "未收录 Commit [" + hash + "] 的详细 Diff。可查询的 Commit: 9f3a2c1, 4e81d90\n\n" + diffs;
        }
        return diffs;
    }
}
