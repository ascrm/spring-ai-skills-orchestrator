import { BarChart3, ArrowDownRight } from 'lucide-react';
import type { RunMetrics } from '../types/api';

interface ComparePanelProps {
  runHistory: RunMetrics[];
}

export function ComparePanel({ runHistory }: ComparePanelProps) {
  if (runHistory.length === 0) {
    return (
      <div className="flex h-full min-h-[260px] flex-col items-center justify-center rounded-xl border border-dashed border-slate-300 bg-slate-50/50 p-6 text-center">
        <BarChart3 className="h-8 w-8 text-slate-300" />
        <p className="mt-2 text-xs font-medium text-slate-600">暂无 A/B 运行对照数据</p>
        <p className="mt-1 max-w-sm text-[11.5px] text-slate-400">
          在同一会话下，分别在「渐进式编排」和「全量注入基线」模式下运行同一故障问题，即可生成真实 API Token 消耗对照表。
        </p>
      </div>
    );
  }

  const latestOrch = [...runHistory].reverse().find((r) => r.mode === 'ORCHESTRATED');
  const latestNaive = [...runHistory].reverse().find((r) => r.mode === 'NAIVE_BASELINE');
  const maxTokens = Math.max(
    ...runHistory.map((r) => Math.max(r.mainTotalTokens, r.initialPromptTokens, 1))
  );

  const mainSavePct =
    latestOrch && latestNaive && latestNaive.mainTotalTokens > 0
      ? Math.round(
          ((latestNaive.mainTotalTokens - latestOrch.mainTotalTokens) * 1000) /
            latestNaive.mainTotalTokens
        ) / 10
      : null;

  return (
    <div className="space-y-4">
      {latestOrch && latestNaive ? (
        <div className="rounded-xl border border-emerald-200 bg-emerald-50/60 p-3.5">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-emerald-900">
              真实 A/B 实测对比结论（同一会话最近两次对照）
            </span>
            {mainSavePct !== null ? (
              <span className="inline-flex items-center gap-1 rounded-full bg-emerald-600 px-2.5 py-0.5 font-mono text-[11px] font-semibold text-white">
                <ArrowDownRight className="h-3.5 w-3.5" />
                主控总消耗节省 {mainSavePct}%
              </span>
            ) : null}
          </div>
          <div className="mt-2.5 grid grid-cols-3 gap-2.5 text-xs tabular-nums">
            <div className="rounded-lg bg-white p-2.5 border border-emerald-100">
              <div className="text-[11px] text-slate-500">初始 Prompt 对比</div>
              <div className="mt-1 font-mono font-semibold text-slate-900">
                <span className="text-emerald-700">{latestOrch.initialPromptTokens}</span>
                <span className="mx-1 text-slate-400">vs</span>
                <span className="text-rose-600">{latestNaive.initialPromptTokens}</span>
              </div>
            </div>
            <div className="rounded-lg bg-white p-2.5 border border-emerald-100">
              <div className="text-[11px] text-slate-500">主控实耗总 Tokens</div>
              <div className="mt-1 font-mono font-semibold text-slate-900">
                <span className="text-emerald-700">{latestOrch.mainTotalTokens}</span>
                <span className="mx-1 text-slate-400">vs</span>
                <span className="text-rose-600">{latestNaive.mainTotalTokens}</span>
              </div>
            </div>
            <div className="rounded-lg bg-white p-2.5 border border-emerald-100">
              <div className="text-[11px] text-slate-500">Subagent 噪声隔离</div>
              <div className="mt-1 font-mono font-semibold text-amber-700">
                {latestOrch.contextIsolationPercent}%
              </div>
            </div>
          </div>
        </div>
      ) : null}

      <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
        <table className="w-full border-collapse text-left text-xs tabular-nums">
          <thead>
            <tr className="border-b border-slate-200 bg-slate-50 text-[11px] font-semibold text-slate-600">
              <th className="px-3 py-2">#</th>
              <th className="px-3 py-2">模式</th>
              <th className="px-3 py-2">初始 Prompt</th>
              <th className="px-3 py-2">主控总 Tokens</th>
              <th className="px-3 py-2">Subagent 隔离</th>
              <th className="px-3 py-2">调用次数</th>
              <th className="px-3 py-2">耗时</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {runHistory.map((r, idx) => {
              const isOrch = r.mode === 'ORCHESTRATED';
              return (
                <tr key={r.runId} className="hover:bg-slate-50/70">
                  <td className="px-3 py-2 font-mono text-slate-400">{idx + 1}</td>
                  <td className="px-3 py-2">
                    <span
                      className={`inline-block rounded px-2 py-0.5 text-[11px] font-semibold ${
                        isOrch
                          ? 'bg-emerald-50 text-emerald-700'
                          : 'bg-rose-50 text-rose-700'
                      }`}
                    >
                      {isOrch ? '渐进式编排' : '全量基线'}
                    </span>
                  </td>
                  <td className="px-3 py-2 font-mono">
                    {r.initialPromptTokens}
                    {isOrch ? (
                      <span className="ml-1 text-emerald-600">
                        (-{r.initialTokenSavingsPercent}%)
                      </span>
                    ) : null}
                  </td>
                  <td className="px-3 py-2 font-mono font-semibold text-slate-900">
                    {r.mainTotalTokens}
                  </td>
                  <td className="px-3 py-2 font-mono text-slate-600">
                    {r.subagentRawTokens > 0
                      ? `${r.subagentRawTokens} → ${r.subagentReturnedTokens} (${r.contextIsolationPercent}%)`
                      : '-'}
                  </td>
                  <td className="px-3 py-2 text-slate-500">
                    {r.totalLlmCalls} LLM / {r.totalToolCalls} Tool
                  </td>
                  <td className="px-3 py-2 font-mono text-slate-500">
                    {(r.durationMs / 1000).toFixed(1)}s
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>

      <div className="space-y-2.5 rounded-xl border border-slate-200 bg-white p-3.5">
        <div className="text-xs font-semibold text-slate-700">主控上下文 Token 消耗柱状对照</div>
        {runHistory.map((r, idx) => {
          const isOrch = r.mode === 'ORCHESTRATED';
          const pct = Math.max(5, Math.round((r.mainTotalTokens * 100) / maxTokens));
          return (
            <div key={r.runId} className="space-y-1 text-[11.5px] tabular-nums">
              <div className="flex justify-between text-slate-600">
                <span>
                  #{idx + 1} {isOrch ? '渐进式编排' : '全量注入基线'} · {r.userQuery.slice(0, 26)}
                  {r.userQuery.length > 26 ? '...' : ''}
                </span>
                <span className="font-mono font-semibold text-slate-900">
                  {r.mainTotalTokens} tok
                </span>
              </div>
              <div className="h-2.5 w-full overflow-hidden rounded-full bg-slate-100">
                <div
                  className={`h-full rounded-full transition-all ${
                    isOrch ? 'bg-emerald-500' : 'bg-rose-500'
                  }`}
                  style={{ width: `${pct}%` }}
                />
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}
