import { useEffect, useRef, type FormEvent, type KeyboardEvent } from 'react';
import { Bot, Send, Square, Terminal, User, AlertCircle, Loader2 } from 'lucide-react';
import type { ChatMessage, ExecutionMode } from '../types/api';
import { MarkdownRenderer } from './MarkdownRenderer';

interface ChatPanelProps {
  messages: ChatMessage[];
  input: string;
  onInputChange: (val: string) => void;
  mode: ExecutionMode;
  running: boolean;
  onSubmit: () => void;
  onStop: () => void;
  onQuickStart: (prompt: string) => void;
  quickPrompt: string;
}

export function ChatPanel({
  messages,
  input,
  onInputChange,
  mode,
  running,
  onSubmit,
  onStop,
  onQuickStart,
  quickPrompt,
}: ChatPanelProps) {
  const scrollRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const el = scrollRef.current;
    if (el) {
      el.scrollTop = el.scrollHeight;
    }
  }, [messages]);

  const handleFormSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (!running && input.trim()) {
      onSubmit();
    }
  };

  const handleKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      if (!running && input.trim()) {
        onSubmit();
      }
    }
  };

  return (
    <section className="flex min-h-0 flex-col overflow-hidden rounded-xl border border-slate-200 bg-white">
      <div className="flex items-center justify-between border-b border-slate-200 px-4 py-2.5">
        <div className="flex items-center gap-2">
          <Terminal className="h-4 w-4 text-indigo-600" />
          <h2 className="text-sm font-semibold text-slate-900">故障排查主控对话</h2>
        </div>
        <span
          className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-medium ${
            running
              ? 'bg-indigo-50 text-indigo-700 border border-indigo-200'
              : 'bg-slate-100 text-slate-600'
          }`}
        >
          {running ? <Loader2 className="h-3 w-3 animate-spin" /> : null}
          {running ? '编排推理中' : '就绪'}
        </span>
      </div>

      <div ref={scrollRef} className="flex-1 space-y-4 overflow-y-auto p-4">
        {messages.length === 0 ? (
          <div className="rounded-xl border border-dashed border-slate-300 bg-slate-50/70 p-5">
            <div className="flex items-start justify-between gap-4">
              <div>
                <span className="inline-block rounded bg-amber-100 px-2 py-0.5 text-[11px] font-semibold text-amber-800">
                  仿真故障现场 · P0 级事故
                </span>
                <h3 className="mt-2 text-base font-semibold text-slate-900">
                  2026-12-15 14:20 支付回调接口 504 雪崩排查
                </h3>
                <p className="mt-1.5 text-xs leading-relaxed text-slate-600">
                  后端已内置完整的网关/微服务日志、Spring 事务源码、MySQL 慢查询与 EXPLAIN、JVM Thread Dump、Git Diff 与发布拓扑。
                  发送问题后，右侧将实时呈现 L1/L2/L3 按需披露、工具热挂载以及虚拟线程并行 Subagent 隔离压缩过程。
                </p>
              </div>
            </div>

            <div className="mt-4 flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={() => onQuickStart(quickPrompt)}
                className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-medium text-white transition hover:bg-indigo-700 cursor-pointer"
              >
                <Send className="h-3.5 w-3.5" />
                一键开始「504 雪崩」多维并行排查
              </button>
              <span className="text-[11.5px] text-slate-500">
                可切换顶部「全量注入基线」重跑对比真实 Token 消耗
              </span>
            </div>
          </div>
        ) : null}

        {messages.map((msg) => {
          if (msg.role === 'user') {
            return (
              <div key={msg.id} className="flex justify-end gap-2.5">
                <div className="max-w-[85%] space-y-1">
                  <div className="flex items-center justify-end gap-2 text-[11px] text-slate-400">
                    <span>
                      {msg.mode === 'ORCHESTRATED' ? '渐进式编排' : '全量注入基线'}
                    </span>
                    <span>{new Date(msg.timestamp).toLocaleTimeString()}</span>
                  </div>
                  <div className="rounded-2xl rounded-tr-sm bg-indigo-600 px-4 py-2.5 text-[13.5px] leading-relaxed text-white shadow-xs">
                    {msg.content}
                  </div>
                </div>
                <div className="mt-5 flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-indigo-100 text-indigo-700">
                  <User className="h-4 w-4" />
                </div>
              </div>
            );
          }

          return (
            <div key={msg.id} className="flex items-start gap-2.5">
              <div className="mt-5 flex h-7 w-7 shrink-0 items-center justify-center rounded-full border border-slate-200 bg-slate-100 text-slate-700">
                <Bot className="h-4 w-4" />
              </div>
              <div className="min-w-0 flex-1 space-y-1">
                <div className="flex items-center gap-2 text-[11px] text-slate-500">
                  <span className="font-semibold text-slate-700">主控诊断报告</span>
                  <span
                    className={`rounded px-1.5 py-0.5 font-medium ${
                      msg.mode === 'ORCHESTRATED'
                        ? 'bg-emerald-50 text-emerald-700'
                        : 'bg-rose-50 text-rose-700'
                    }`}
                  >
                    {msg.mode === 'ORCHESTRATED' ? 'ORCHESTRATED' : 'NAIVE_BASELINE'}
                  </span>
                  <span>{new Date(msg.timestamp).toLocaleTimeString()}</span>
                </div>

                <div className="rounded-xl border border-slate-200 bg-slate-50/50 px-4 py-3">
                  {msg.status === 'streaming' ? (
                    <div className="flex items-center gap-2.5 py-1 text-xs text-indigo-700">
                      <Loader2 className="h-4 w-4 animate-spin shrink-0" />
                      <span>{msg.livePhase || '正在调度工具与 Subagent 分析现场证据...'}</span>
                    </div>
                  ) : msg.status === 'error' ? (
                    <div className="flex items-start gap-2 text-xs text-rose-700">
                      <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
                      <span>{msg.content}</span>
                    </div>
                  ) : (
                    <MarkdownRenderer content={msg.content} />
                  )}
                </div>
              </div>
            </div>
          );
        })}
      </div>

      <form onSubmit={handleFormSubmit} className="border-t border-slate-200 bg-white p-3">
        <textarea
          rows={3}
          value={input}
          onChange={(e) => onInputChange(e.target.value)}
          onKeyDown={handleKeyDown}
          placeholder="输入生产故障现象或追问问题（Enter 发送，Shift+Enter 换行）..."
          className="w-full resize-none rounded-lg border border-slate-300 bg-white px-3 py-2 text-[13.5px] text-slate-900 placeholder:text-slate-400 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/15"
        />
        <div className="mt-2 flex items-center justify-between gap-3">
          <span className="text-[11.5px] text-slate-500">
            {mode === 'ORCHESTRATED'
              ? '当前为渐进式编排：仅加载 L1 摘要 + 3 元工具，高噪声子任务自动隔离'
              : '当前为全量基线模式：一次性注入全部 6 个 SOP 与 13 个领域工具'}
          </span>
          {running ? (
            <button
              type="button"
              onClick={onStop}
              className="inline-flex items-center gap-1.5 rounded-lg bg-rose-600 px-3.5 py-1.5 text-xs font-semibold text-white transition hover:bg-rose-700 cursor-pointer"
            >
              <Square className="h-3.5 w-3.5 fill-current" />
              停止
            </button>
          ) : (
            <button
              type="submit"
              disabled={!input.trim()}
              className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-3.5 py-1.5 text-xs font-semibold text-white transition hover:bg-indigo-700 cursor-pointer disabled:cursor-not-allowed disabled:opacity-50"
            >
              <Send className="h-3.5 w-3.5" />
              开始诊断
            </button>
          )}
        </div>
      </form>
    </section>
  );
}
