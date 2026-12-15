import { useState } from 'react';
import { X, Wrench, FileText, Layers } from 'lucide-react';
import type { SkillItem } from '../types/api';
import { MarkdownRenderer } from './MarkdownRenderer';

interface SkillDetailDrawerProps {
  skill: SkillItem | null;
  onClose: () => void;
}

export function SkillDetailDrawer({ skill, onClose }: SkillDetailDrawerProps) {
  const [activeTab, setActiveTab] = useState<'sop' | 'refs'>('sop');

  if (!skill) {
    return null;
  }

  const refEntries = Object.entries(skill.referenceContents ?? {});

  return (
    <div
      className="fixed inset-0 z-50 flex justify-end bg-slate-900/35 backdrop-blur-[1px]"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
    >
      <div
        className="flex h-full w-full max-w-2xl flex-col border-l border-slate-200 bg-white shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-start justify-between border-b border-slate-200 px-5 py-4">
          <div>
            <div className="flex items-center gap-2">
              <Layers className="h-4 w-4 text-indigo-600" />
              <h3 className="font-mono text-base font-bold text-slate-900">{skill.name}</h3>
              <span className="rounded bg-slate-100 px-2 py-0.5 font-mono text-[11px] text-slate-600">
                {skill.sourceType}
              </span>
            </div>
            <p className="mt-1 text-xs text-slate-500">{skill.description}</p>
            <div className="mt-2 flex flex-wrap gap-1.5">
              {skill.allowedTools.map((t) => (
                <span
                  key={t}
                  className="inline-flex items-center gap-1 rounded bg-emerald-50 px-2 py-0.5 font-mono text-[11px] font-medium text-emerald-700 border border-emerald-200"
                >
                  <Wrench className="h-3 w-3" />
                  {t}
                </span>
              ))}
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-slate-400 transition hover:bg-slate-100 hover:text-slate-700 cursor-pointer"
            aria-label="关闭详情"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="flex items-center justify-between border-b border-slate-200 bg-slate-50 px-5">
          <div className="flex gap-4">
            <button
              type="button"
              onClick={() => setActiveTab('sop')}
              className={`border-b-2 py-2.5 text-xs font-semibold transition cursor-pointer ${
                activeTab === 'sop'
                  ? 'border-indigo-600 text-indigo-600'
                  : 'border-transparent text-slate-500 hover:text-slate-800'
              }`}
            >
              L2 完整 SOP ({skill.l2Tokens} tokens)
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('refs')}
              className={`border-b-2 py-2.5 text-xs font-semibold transition cursor-pointer ${
                activeTab === 'refs'
                  ? 'border-indigo-600 text-indigo-600'
                  : 'border-transparent text-slate-500 hover:text-slate-800'
              }`}
            >
              L3 参考文档 ({refEntries.length})
            </button>
          </div>

          <div className="font-mono text-[11px] text-slate-500 tabular-nums">
            L1: {skill.l1Tokens} tok · L3: {skill.l3TotalTokens} tok
          </div>
        </div>

        <div className="flex-1 overflow-y-auto p-5">
          {activeTab === 'sop' ? (
            <MarkdownRenderer content={skill.sopBody} />
          ) : refEntries.length === 0 ? (
            <p className="text-xs text-slate-500">该 Skill 未附带 L3 参考文档。</p>
          ) : (
            <div className="space-y-6">
              {refEntries.map(([name, body]) => (
                <div key={name} className="rounded-xl border border-slate-200 bg-slate-50/50 p-4">
                  <div className="mb-3 flex items-center gap-1.5 font-mono text-xs font-semibold text-amber-700">
                    <FileText className="h-4 w-4" />
                    <span>references/{name}</span>
                  </div>
                  <MarkdownRenderer content={body} />
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
