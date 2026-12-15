import { BookOpen, Wrench, FileText, ChevronRight } from 'lucide-react';
import type { BaselineSummary, SkillItem } from '../types/api';

interface SkillsCatalogPanelProps {
  skills: SkillItem[];
  baseline: BaselineSummary | null;
  activatedSkills: string[];
  onSelectSkill: (skill: SkillItem) => void;
}

export function SkillsCatalogPanel({
  skills,
  baseline,
  activatedSkills,
  onSelectSkill,
}: SkillsCatalogPanelProps) {
  return (
    <div className="space-y-3.5">
      {baseline ? (
        <div className="rounded-xl border border-emerald-200 bg-emerald-50/60 p-3 text-xs leading-relaxed text-emerald-950">
          <strong>基线量化拆解：</strong>全部 {baseline.skillCount} 个 Skill 若一次性注入需{' '}
          <code className="font-mono font-semibold">{baseline.naiveBaselineInitialTokens}</code>{' '}
          tokens（L2 SOP {baseline.allL2SopTokens} + {baseline.totalDomainTools} 个工具 Schema{' '}
          {baseline.allDomainToolsTokens}）。渐进式启动仅注入{' '}
          <code className="font-mono font-semibold">{baseline.orchestratedInitialTokens}</code>{' '}
          tokens（L1 摘要 {baseline.l1SummaryTokens} + 3 元工具 {baseline.metaToolSchemaTokens}），
          <strong className="text-emerald-700">
            初始节省 {baseline.initialTokenSavingsPercent}%
          </strong>
          ；另有 {baseline.allL3ReferenceTokens} tokens 的 L3 参考文档按需懒加载。
        </div>
      ) : null}

      <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
        {skills.map((skill) => {
          const isActive = activatedSkills.includes(skill.name);
          return (
            <button
              key={skill.name}
              type="button"
              onClick={() => onSelectSkill(skill)}
              className={`group flex flex-col justify-between rounded-xl border p-3 text-left transition cursor-pointer ${
                isActive
                  ? 'border-emerald-300 bg-emerald-50/30 hover:border-emerald-400'
                  : 'border-slate-200 bg-white hover:border-indigo-300'
              }`}
            >
              <div>
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-1.5">
                    <BookOpen className="h-3.5 w-3.5 text-indigo-600" />
                    <span className="font-mono text-xs font-semibold text-slate-900 group-hover:text-indigo-700">
                      {skill.name}
                    </span>
                  </div>
                  <div className="flex items-center gap-1">
                    <span className="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-500">
                      {skill.sourceType}
                    </span>
                    <ChevronRight className="h-3.5 w-3.5 text-slate-400 group-hover:text-indigo-600" />
                  </div>
                </div>

                <p className="mt-1.5 line-clamp-2 text-[11.5px] leading-relaxed text-slate-600">
                  {skill.description}
                </p>
              </div>

              <div className="mt-3 space-y-2">
                <div className="flex items-center gap-2 font-mono text-[10.5px] text-slate-500 tabular-nums">
                  <span className="rounded bg-slate-100 px-1.5 py-0.5">
                    L1: {skill.l1Tokens}
                  </span>
                  <span className="rounded bg-indigo-50 px-1.5 py-0.5 text-indigo-700">
                    L2: {skill.l2Tokens}
                  </span>
                  <span className="rounded bg-amber-50 px-1.5 py-0.5 text-amber-700">
                    L3: {skill.l3TotalTokens}
                  </span>
                </div>

                <div className="flex flex-wrap gap-1">
                  {skill.allowedTools.map((tool) => (
                    <span
                      key={tool}
                      className="inline-flex items-center gap-1 rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[10.5px] text-slate-700"
                    >
                      <Wrench className="h-2.5 w-2.5 text-slate-400" />
                      {tool}
                    </span>
                  ))}
                  {skill.references.map((ref) => (
                    <span
                      key={ref}
                      className="inline-flex items-center gap-1 rounded bg-amber-50 px-1.5 py-0.5 font-mono text-[10.5px] text-amber-700"
                    >
                      <FileText className="h-2.5 w-2.5" />
                      {ref}
                    </span>
                  ))}
                </div>
              </div>
            </button>
          );
        })}
      </div>
    </div>
  );
}
