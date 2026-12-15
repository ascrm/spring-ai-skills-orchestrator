import { useState } from 'react';
import {
  Activity,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Cpu,
  FileText,
  GitBranch,
  Loader2,
  Wrench,
  AlertTriangle,
  Zap,
} from 'lucide-react';
import type { SubagentTraceState, TraceEvent, TraceTimelineItem } from '../types/api';

interface TracePanelProps {
  items: TraceTimelineItem[];
  subagents: Record<string, SubagentTraceState>;
}

function SubagentSandboxCard({ sub }: { sub: SubagentTraceState }) {
  const [stepsExpanded, setStepsExpanded] = useState(sub.status === 'running');
  const returnedPct =
    sub.rawTokensConsumed > 0
      ? Math.max(4, Math.round((sub.returnedTokens * 100) / sub.rawTokensConsumed))
      : 10;

  return (
    <div
      className={`ml-4 rounded-xl border p-3 transition ${
        sub.status === 'done'
          ? 'border-emerald-200 bg-emerald-50/35'
          : sub.status === 'error'
          ? 'border-rose-200 bg-rose-50/40'
          : 'border-amber-200 bg-amber-50/45'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          {sub.status === 'running' ? (
            <Loader2 className="h-4 w-4 animate-spin text-amber-600" />
          ) : sub.status === 'done' ? (
            <CheckCircle2 className="h-4 w-4 text-emerald-600" />
          ) : (
            <AlertTriangle className="h-4 w-4 text-rose-600" />
          )}
          <span className="font-mono text-xs font-semibold text-slate-900">
            Subagent · {sub.skillName}
          </span>
          <span className="rounded bg-white/80 px-1.5 py-0.5 font-mono text-[10px] text-slate-500 border border-slate-200">
            {sub.model}
          </span>
        </div>

        <div className="flex items-center gap-2 text-[11px] tabular-nums">
          {sub.status === 'done' ? (
            <>
              <span className="rounded-full bg-emerald-100 px-2 py-0.5 font-semibold text-emerald-800">
                隔离压缩 {sub.compressionPercent}%
              </span>
              <span className="font-mono text-slate-500">
                {(sub.durationMs / 1000).toFixed(1)}s
              </span>
            </>
          ) : (
            <span className="text-amber-700 font-medium">沙箱执行中...</span>
          )}
        </div>
      </div>

      <p className="mt-1.5 text-xs text-slate-600">{sub.taskGoal}</p>

      {sub.status === 'done' && sub.rawTokensConsumed > 0 ? (
        <div className="mt-2.5 rounded-lg border border-slate-200/80 bg-white p-2 text-[11px] tabular-nums">
          <div className="flex items-center justify-between text-slate-600">
            <span>沙箱内部原始消耗 vs 返回主控摘要</span>
            <span className="font-mono font-semibold text-slate-800">
              {sub.rawTokensConsumed} → {sub.returnedTokens} tok
            </span>
          </div>
          <div className="mt-1.5 flex h-1.5 w-full overflow-hidden rounded-full bg-slate-200">
            <div
              className="h-full bg-emerald-500"
              style={{ width: `${returnedPct}%` }}
              title={`返回主控 ${sub.returnedTokens} tokens`}
            />
          </div>
        </div>
      ) : null}

      {sub.steps.length > 0 ? (
        <div className="mt-2">
          <button
            type="button"
            onClick={() => setStepsExpanded((v) => !v)}
            className="inline-flex items-center gap-1 text-[11px] font-medium text-slate-600 hover:text-slate-900 cursor-pointer"
          >
            {stepsExpanded ? (
              <ChevronDown className="h-3.5 w-3.5" />
            ) : (
              <ChevronRight className="h-3.5 w-3.5" />
            )}
            <span>沙箱内部推理轨迹（{sub.steps.length} 步）</span>
          </button>

          {stepsExpanded ? (
            <ul className="mt-1.5 space-y-1 border-l border-slate-300 pl-3 text-[11.5px] text-slate-600">
              {sub.steps.map((st) => (
                <li key={st.id} className="flex items-center justify-between gap-2">
                  <span>{st.title}</span>
                  {st.tokens ? (
                    <span className="font-mono text-[10.5px] text-slate-400 tabular-nums">
                      {st.tokens} tok
                    </span>
                  ) : null}
                </li>
              ))}
            </ul>
          ) : null}
        </div>
      ) : null}

      {sub.summary ? (
        <div className="mt-2.5 rounded-lg border border-slate-200 bg-white p-2.5 text-xs">
          <div className="font-semibold text-slate-800">返回主控压缩结论</div>
          <p className="mt-1 text-slate-700 leading-relaxed">{sub.summary}</p>
          {sub.keyFindings.length > 0 ? (
            <ul className="mt-1.5 list-disc space-y-0.5 pl-4 text-[11.5px] text-slate-600">
              {sub.keyFindings.map((f, idx) => (
                <li key={idx}>{f}</li>
              ))}
            </ul>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}

function MainTraceNode({ event }: { event: TraceEvent }) {
  const p = event.payload;

  if (event.type === 'SKILL_ACTIVATED') {
    const tools = (p.mountedTools as string[] | undefined) ?? [];
    return (
      <div className="rounded-xl border border-emerald-200 bg-emerald-50/50 p-3">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-xs font-semibold text-emerald-900">
            <Zap className="h-4 w-4 text-emerald-600" />
            <span>{event.title}</span>
          </div>
          <span className="font-mono text-[11px] text-emerald-700 tabular-nums">
            +{String(p.l2Tokens ?? 0)} L2 tok
          </span>
        </div>
        {tools.length > 0 ? (
          <div className="mt-2 flex flex-wrap gap-1.5">
            {tools.map((t) => (
              <span
                key={t}
                className="rounded bg-white px-2 py-0.5 font-mono text-[11px] font-medium text-emerald-700 border border-emerald-200"
              >
                @Tool {t}
              </span>
            ))}
          </div>
        ) : null}
      </div>
    );
  }

  if (event.type === 'PARALLEL_FANOUT') {
    return (
      <div className="flex items-center justify-between rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-900">
        <div className="flex items-center gap-2 font-semibold">
          <GitBranch className="h-4 w-4 text-amber-600" />
          <span>{event.title}</span>
        </div>
        <span className="font-mono text-[11px] text-amber-700">Java 21 Virtual Threads</span>
      </div>
    );
  }

  if (event.type === 'ERROR') {
    return (
      <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2.5 text-xs text-rose-800">
        <div className="flex items-center gap-2 font-semibold">
          <AlertTriangle className="h-4 w-4 text-rose-600" />
          <span>{event.title}</span>
        </div>
        <p className="mt-1 text-rose-700">{String(p.message ?? '')}</p>
      </div>
    );
  }

  let detail = '';
  let icon = <Activity className="h-3.5 w-3.5 text-indigo-600" />;
  if (event.type === 'SKILL_CATALOG_LOADED') {
    detail = `初始工具 ${String(p.initialToolCount ?? 0)} 个 · 首轮注入 ${String(
      p.initialPromptTokens ?? 0
    )} tok（基线 ${String(p.naiveBaselineInitialTokens ?? 0)} tok）`;
  } else if (event.type === 'LLM_TURN_COMPLETED') {
    icon = <Cpu className="h-3.5 w-3.5 text-indigo-600" />;
    detail = `Prompt ${String(p.promptTokens ?? 0)} / Output ${String(
      p.completionTokens ?? 0
    )} tok${
      p.hasToolCalls ? ` · 发起 ${String(p.toolCallCount ?? 0)} 个工具调用` : ' · 收敛生成报告'
    }`;
  } else if (event.type === 'TOOL_CALLED' || event.type === 'TOOL_COMPLETED') {
    icon = <Wrench className="h-3.5 w-3.5 text-slate-600" />;
    detail =
      event.type === 'TOOL_COMPLETED'
        ? `返回 ${String(p.resultTokens ?? 0)} tokens`
        : `参数: ${String(p.arguments ?? '')}`;
  } else if (event.type === 'SKILL_REF_READ') {
    icon = <FileText className="h-3.5 w-3.5 text-indigo-600" />;
    detail = `按需读取 L3 文档 (${String(p.tokens ?? 0)} tokens)`;
  }

  return (
    <div className="rounded-lg border border-slate-200 bg-white px-3 py-2">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2 text-xs font-medium text-slate-800">
          {icon}
          <span>{event.title}</span>
        </div>
        <span className="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-500">
          {event.type}
        </span>
      </div>
      {detail ? (
        <p className="mt-1 pl-5.5 font-mono text-[11px] text-slate-500 break-all">{detail}</p>
      ) : null}
    </div>
  );
}

export function TracePanel({ items, subagents }: TracePanelProps) {
  if (items.length === 0) {
    return (
      <div className="flex h-full min-h-[260px] flex-col items-center justify-center rounded-xl border border-dashed border-slate-300 bg-slate-50/50 p-6 text-center">
        <Activity className="h-8 w-8 text-slate-300" />
        <p className="mt-2 text-xs font-medium text-slate-600">等待开始诊断</p>
        <p className="mt-1 max-w-xs text-[11.5px] text-slate-400">
          发送故障问题后，这里将实时呈现主控 ReAct 轮次、Skill L2/L3 热激活与并行 Subagent 隔离沙箱。
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-2.5">
      {items.map((item) => {
        if (item.kind === 'subagent') {
          const sub = subagents[item.subagentId];
          return sub ? <SubagentSandboxCard key={item.id} sub={sub} /> : null;
        }
        return <MainTraceNode key={item.id} event={item.event} />;
      })}
    </div>
  );
}
