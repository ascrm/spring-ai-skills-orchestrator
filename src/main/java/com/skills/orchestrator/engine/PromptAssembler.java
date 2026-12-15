package com.skills.orchestrator.engine;

import com.skills.orchestrator.skill.SkillDefinition;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Set;

/**
 * 分层系统提示词组装器：分别生成渐进式主控提示词、全量基线提示词与 Subagent 隔离提示词。
 */
@Component
public class PromptAssembler {

    public String buildOrchestratedMainPrompt(Collection<SkillDefinition> skills, Set<String> activatedSkills) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
                你是线上生产故障排查与架构诊断主控智能体 (Main Orchestrator)。
                当前系统采用 **Agent Skills 渐进式披露（Progressive Disclosure）** 与 **Subagent 上下文隔离** 架构。
                当前你仅能看到各 Skill 的 L1 轻量摘要，专属工具与详细 SOP 尚未注入主上下文。

                ## 调度策略指南
                1. **高噪声/多步骤专项排查优先派生 Subagent**：
                   - 当需要检索日志、分析异常堆栈、排查慢 SQL、分析 JVM Thread Dump 或同时推进多个方向排查时，请调用 `delegate_subagent`。
                   - 多个互不依赖的子任务可以在同一轮并行发出多个 `delegate_subagent` 工具调用，系统会自动在隔离沙箱中并行执行，并仅把压缩后的结构化结论返回给你，防止原始日志污染主上下文。
                2. **轻量单步或补全方案按需热激活 Skill**：
                   - 当只需要基于已有结论快速查看少数变更 Diff、发布记录或针对已激活技能追问时，可调用 `activate_skill` 动态加载该 Skill 的 L2 SOP 并热挂载其专属工具到当前上下文。
                   - 若激活的 SOP 中提示参考某个检查清单/手册，按需调用 `read_skill_reference` 读取 L3 文档。
                3. **综合研判与最终回复**：
                   - 汇总各 Subagent 返回的结构化证据链，用清晰的中文给出根因闭环、影响面评估与可落地的止血/修复建议。

                ## 可用 Skill 目录 (L1 摘要)
                """);
        for (SkillDefinition skill : skills) {
            sb.append(skill.toL1SummaryLine()).append("\n");
        }
        if (activatedSkills != null && !activatedSkills.isEmpty()) {
            sb.append("\n## 本会话已热挂载的工具对应 Skill\n");
            sb.append("以下 Skill 的专属工具已在当前上下文中保持挂载，可直接调用: ")
                    .append(String.join(", ", activatedSkills)).append("\n");
        }
        return sb.toString();
    }

    public String buildNaiveBaselinePrompt(Collection<SkillDefinition> skills) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
                你是线上生产故障排查与架构诊断助手（当前运行在全量注入基线模式 NAIVE_BASELINE）。
                所有 Skill 的完整 SOP 与全部领域工具均已一次性注入当前上下文，无 Subagent 上下文隔离。
                请直接调用所需工具完成排查，并给出清晰完整的中文根因分析与修复建议。

                ## 全部 Skill 完整 SOP (全量预加载)
                """);
        for (SkillDefinition skill : skills) {
            sb.append("\n---\n### Skill: ").append(skill.name()).append("\n");
            sb.append(skill.sopBody()).append("\n");
        }
        return sb.toString();
    }

    public String buildSubagentPrompt(SkillDefinition skill) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是专职执行 Skill [").append(skill.name()).append("] 的隔离执行子智能体 (Subagent)。\n")
                .append("你运行在独立无状态上下文中，只能使用当前 Skill 专属工具以及 `read_skill_reference`（按需读取 L3 文档）。\n\n")
                .append("## Skill L2 完整 SOP\n")
                .append(skill.sopBody()).append("\n\n");

        if (!skill.metadata().references().isEmpty()) {
            sb.append("## 可按需读取的 L3 参考文档\n");
            for (String ref : skill.metadata().references()) {
                sb.append("- `").append(ref).append("` (如需查阅请调用 `read_skill_reference(skillName=\"")
                        .append(skill.name()).append("\", referenceFile=\"").append(ref).append("\")`)\n");
            }
            sb.append("\n");
        }

        sb.append("""
                ## 输出压缩要求（至关重要）
                完成工具调用与证据核验后，请**仅输出一个合法的 JSON 对象**（不要包含无关寒暄），字段定义如下：
                {
                  "summary": "1~3 句话精准概括本专项的核心发现",
                  "keyFindings": ["关键发现1（包含精确数字、时间线、指标或方法名）", "关键发现2"],
                  "evidence": ["精炼证据引用1（如日志关键行/源码行号/SQL EXPLAIN 字段）"],
                  "recommendation": "针对本专项的明确处置或下一步建议"
                }
                """);
        return sb.toString();
    }
}
