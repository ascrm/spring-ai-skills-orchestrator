import { Sparkles, CheckCircle2, Play, ShieldCheck } from 'lucide-react';
import type { BaselineSummary, PresetScenario } from '../types/api';

interface LeftSidebarProps {
  sessionId: string;
  baseline: BaselineSummary | null;
  activatedSkills: string[];
  allSkillNames: string[];
  scenarios: PresetScenario[];
  running: boolean;
  onSelectScenario: (prompt: string) => void;
}

const TAG_STYLES: Record<PresetScenario['tagTone'], string> = {
  amber: 'bg-amber-50 text-amber-700 border-amber-200/80',
  emerald: 'bg-emerald-50 text-emerald-700 border-emerald-200/80',
  indigo: 'bg-indigo-50 text-indigo-700 border-indigo-200/80',
};

export function LeftSidebar({
  sessionId,
  baseline,
  activatedSkills,
  allSkillNames,
  scenarios,
  running,
  onSelectScenario,
}: LeftSidebarProps) {
  const savings = baseline?.initialTokenSavingsPercent ?? 0;
  const orchTokens = baseline?.orchestratedInitialTokens ?? 0;
  const naiveTokens = baseline?.naiveBaselineInitialTokens ?? 0;
  const ratioPct = naiveTokens > 0 ? Math.max(6, Math.round((orchTokens * 100) / naiveTokens)) : 15;

  return (
    <aside className="flex flex-col gap-3.5 overflow-y-auto pr-0.5">
      {/* 初始披露 Token 对比仪表 */}
      <div className="rounded-xl border border-slate-200 bg-white p-3.5">
        <div className="flex items-center justify-between">
          <span className="text-xs font-semibold text-slate-700">渐进式初始负载节省</span>
          <ShieldCheck className="h-4 w-4 text-emerald-600" />
        </div>
        <div className="mt-1.5 flex items-baseline gap-2">
          <span className="font-mono text-2xl font-bold tracking-tight text-emerald-600 tabular-nums">
            {baseline ? `${savings}%` : '--'}
          </span>
          <span className="text-xs text-slate-500">首轮 Prompt 压缩</span>
        </div>

        <div className="mt-3 space-y-1.5 text-[11px] tabular-nums">
          <div className="flex justify-between text-slate-600">
            <span>L1 摘要 + 3 元工具</span>
            <span className="font-mono font-semibold text-emerald-700">{orchTokens} tok</span>
          </div>
          <div className="h-1.5 w-full overflow-hidden rounded-full bg-slate-100">
            <div
              className="h-full rounded-full bg-emerald-500 transition-all duration-300"
              style={{ width: `${ratioPct}%` }}
            />
          </div>
          <div className="flex justify-between pt-0.5 text-slate-500">
            <span>全量 SOP + 13 工具基线</span>
            <span className="font-mono font-medium text-rose-600">{naiveTokens} tok</span>
          </div>
          <div className="h-1.5 w-full overflow-hidden rounded-full bg-rose-100">
            <div className="h-full w-full rounded-full bg-rose-500/80" />
          </div>
        </div>
      </div>

      {/* 会话热激活 Skill 状态 */}
      <div className="rounded-xl border border-slate-200 bg-white p-3.5">
        <div className="flex items-center justify-between">
          <span className="text-xs font-semibold text-slate-700">本会话热挂载状态</span>
          <code className="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-500">
            {sessionId}
          </code>
        </div>
        <div className="mt-2.5 flex flex-wrap gap-1.5">
          {allSkillNames.map((name) => {
            const active = activatedSkills.includes(name);
            return (
              <span
                key={name}
                className={`inline-flex items-center gap-1 rounded-md border px-2 py-0.5 font-mono text-[11px] transition ${
                  active
                    ? 'border-emerald-200 bg-emerald-50 font-semibold text-emerald-700'
                    : 'border-slate-200 bg-slate-50 text-slate-500'
                }`}
              >
                {active ? <CheckCircle2 className="h-3 w-3 text-emerald-600" /> : null}
                {name}
              </span>
            );
          })}
        </div>
      </div>

      {/* 预设仿真排障场景 */}
      <div className="rounded-xl border border-slate-200 bg-white p-3.5">
        <div className="mb-2.5 flex items-center gap-1.5">
          <Sparkles className="h-3.5 w-3.5 text-indigo-600" />
          <span className="text-xs font-semibold text-slate-700">内置排障演示剧本</span>
        </div>
        <div className="space-y-2">
          {scenarios.map((item) => (
            <button
              key={item.id}
              type="button"
              disabled={running}
              onClick={() => onSelectScenario(item.prompt)}
              className="group w-full rounded-lg border border-slate-200 bg-slate-50/70 p-2.5 text-left transition hover:border-indigo-300 hover:bg-indigo-50/40 cursor-pointer disabled:cursor-not-allowed disabled:opacity-55"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="text-xs font-semibold text-slate-800 group-hover:text-indigo-700">
                  {item.title}
                </span>
                <span
                  className={`shrink-0 rounded border px-1.5 py-0.5 text-[10px] font-medium ${TAG_STYLES[item.tagTone]}`}
                >
                  {item.tag}
                </span>
              </div>
              <p className="mt-1 line-clamp-2 text-[11.5px] leading-snug text-slate-500">
                {item.description}
              </p>
              <div className="mt-1.5 flex items-center gap-1 text-[11px] font-medium text-indigo-600 opacity-80 group-hover:opacity-100">
                <Play className="h-3 w-3" />
                <span>填入并编辑发送</span>
              </div>
            </button>
          ))}
        </div>
      </div>
    </aside>
  );
}
