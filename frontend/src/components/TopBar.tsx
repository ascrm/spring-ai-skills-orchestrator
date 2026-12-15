import { Layers, Plus, RefreshCw, Cpu } from 'lucide-react';
import type { ExecutionMode } from '../types/api';

interface TopBarProps {
  mode: ExecutionMode;
  onModeChange: (mode: ExecutionMode) => void;
  mainModel: string;
  subagentModel: string;
  running: boolean;
  reloadingSkills: boolean;
  onReloadSkills: () => void;
  onNewSession: () => void;
}

export function TopBar({
  mode,
  onModeChange,
  mainModel,
  subagentModel,
  running,
  reloadingSkills,
  onReloadSkills,
  onNewSession,
}: TopBarProps) {
  return (
    <header className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200 bg-white px-5 py-2.5">
      <div className="flex items-center gap-3">
        <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-indigo-600 text-white shadow-xs">
          <Layers className="h-5 w-5" />
        </div>
        <div>
          <div className="flex items-center gap-2">
            <h1 className="text-[15px] font-semibold tracking-tight text-slate-900">
              Spring AI Skills Orchestrator
            </h1>
            <span className="hidden rounded bg-indigo-50 px-1.5 py-0.5 text-[11px] font-medium text-indigo-700 border border-indigo-200/70 sm:inline-block">
              Java 21 · Spring AI 1.0
            </span>
          </div>
          <p className="text-xs text-slate-500">
            渐进式披露 (L1 / L2 / L3) 与无状态子智能体隔离编排控制台
          </p>
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-2.5">
        <div
          className="inline-flex rounded-lg border border-slate-200 bg-slate-100/80 p-0.5"
          role="group"
          aria-label="运行模式切换"
        >
          <button
            type="button"
            disabled={running}
            onClick={() => onModeChange('ORCHESTRATED')}
            className={`flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition cursor-pointer disabled:cursor-not-allowed disabled:opacity-60 ${
              mode === 'ORCHESTRATED'
                ? 'bg-white text-emerald-700 shadow-xs ring-1 ring-slate-200/80'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <span
              className={`h-1.5 w-1.5 rounded-full ${
                mode === 'ORCHESTRATED' ? 'bg-emerald-500' : 'bg-slate-400'
              }`}
            />
            渐进式编排
          </button>
          <button
            type="button"
            disabled={running}
            onClick={() => onModeChange('NAIVE_BASELINE')}
            className={`flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition cursor-pointer disabled:cursor-not-allowed disabled:opacity-60 ${
              mode === 'NAIVE_BASELINE'
                ? 'bg-white text-rose-700 shadow-xs ring-1 ring-slate-200/80'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <span
              className={`h-1.5 w-1.5 rounded-full ${
                mode === 'NAIVE_BASELINE' ? 'bg-rose-500' : 'bg-slate-400'
              }`}
            />
            全量注入基线
          </button>
        </div>

        <div className="hidden items-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs text-slate-600 lg:flex">
          <Cpu className="h-3.5 w-3.5 text-slate-400" />
          <span>Main:</span>
          <code className="font-mono font-semibold text-slate-800">{mainModel}</code>
          <span className="mx-1 text-slate-300">|</span>
          <span>Sub:</span>
          <code className="font-mono font-semibold text-slate-800">{subagentModel}</code>
        </div>

        <button
          type="button"
          onClick={onReloadSkills}
          disabled={reloadingSkills}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 transition hover:bg-slate-50 cursor-pointer disabled:opacity-60"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${reloadingSkills ? 'animate-spin' : ''}`} />
          重载 Skills
        </button>

        <button
          type="button"
          onClick={onNewSession}
          disabled={running}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-700 transition hover:bg-slate-50 cursor-pointer disabled:opacity-50"
        >
          <Plus className="h-3.5 w-3.5" />
          新会话
        </button>
      </div>
    </header>
  );
}
