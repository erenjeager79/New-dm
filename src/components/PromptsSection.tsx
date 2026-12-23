import { Check, Copy } from 'lucide-react';
import { useState } from 'react';
import type { CompiledPrompts } from '../prompts/promptCompiler';
import type { ModelFormat, PromptTab } from '../types/intro';

interface PromptsSectionProps {
  prompts: CompiledPrompts;
  activeTab: PromptTab;
  modelFormat: ModelFormat;
  onTabChange: (tab: PromptTab) => void;
  onModelChange: (format: ModelFormat) => void;
}

const PROMPT_TABS: Array<{ id: PromptTab; label: string; helper: string }> = [
  {
    id: '9:16',
    label: '9:16 Vertical',
    helper: 'Mobile app splash screen (1080×1920) with safe margins for notches and gesture bars.',
  },
  {
    id: '16:9',
    label: '16:9 Landscape',
    helper: 'Widescreen TV, desktop, and tablet composition (1920×1080) with balanced pure-black space.',
  },
  {
    id: 'audio',
    label: 'Audio & SFX',
    helper: 'Standalone sound-design prompt for deep sub-bass hit and crisp metallic shimmer.',
  },
  {
    id: 'negative',
    label: 'Negative Prompt',
    helper: 'Paste into negative-prompt fields to enforce flat #000000 black and sharp lettering.',
  },
];

const MODEL_FORMATS: Array<{ id: ModelFormat; label: string }> = [
  { id: 'universal', label: 'Universal' },
  { id: 'veo', label: 'Veo' },
  { id: 'kling', label: 'Kling' },
  { id: 'runway', label: 'Runway' },
  { id: 'sora', label: 'Sora' },
];

export function PromptsSection({
  prompts,
  activeTab,
  modelFormat,
  onTabChange,
  onModelChange,
}: PromptsSectionProps) {
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const currentTabMeta = PROMPT_TABS.find((t) => t.id === activeTab) ?? PROMPT_TABS[0];
  const currentText =
    activeTab === '9:16'
      ? prompts.vertical
      : activeTab === '16:9'
        ? prompts.landscape
        : activeTab === 'audio'
          ? prompts.audio
          : prompts.negative;

  const copyToClipboard = async (text: string, key: string) => {
    try {
      await navigator.clipboard.writeText(text);
    } catch {
      const textarea = document.createElement('textarea');
      textarea.value = text;
      textarea.setAttribute('readonly', 'true');
      textarea.style.position = 'fixed';
      textarea.style.opacity = '0';
      document.body.appendChild(textarea);
      textarea.select();
      document.execCommand('copy');
      textarea.remove();
    }
    setCopiedKey(key);
    window.setTimeout(() => {
      setCopiedKey((prev) => (prev === key ? null : prev));
    }, 1800);
  };

  const fullKitText = [
    '=== PHOENIX PLAYER — 9:16 VERTICAL INTRO PROMPT ===',
    prompts.vertical,
    '',
    '=== PHOENIX PLAYER — 16:9 LANDSCAPE INTRO PROMPT ===',
    prompts.landscape,
    '',
    '=== AUDIO & SFX PROMPT ===',
    prompts.audio,
    '',
    '=== NEGATIVE PROMPT ===',
    prompts.negative,
  ].join('\n');

  return (
    <section
      id="prompts"
      className="scroll-mt-24 rounded-xl border border-[#262420] bg-[#111114] p-5 sm:p-6"
    >
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-[#262420] pb-5">
        <div>
          <h2 className="text-lg font-semibold text-[#f0ebe1]">Copy-Ready Prompt Suite</h2>
          <p className="mt-1 max-w-2xl text-sm text-[#a39b8b]">
            Every slider adjustment rewrites these prompts automatically. Attach your Phoenix Player medallion image as the reference frame in your video generator.
          </p>
        </div>

        <button
          type="button"
          onClick={() => void copyToClipboard(fullKitText, 'all')}
          className="inline-flex items-center gap-2 whitespace-nowrap shrink-0 rounded-lg border border-[#3a352c] bg-[#070709] px-4 py-2 text-xs font-medium text-[#f0ebe1] transition-colors hover:border-[#d4af6a] hover:text-[#f2ce82] cursor-pointer"
        >
          {copiedKey === 'all' ? (
            <>
              <Check className="h-3.5 w-3.5 text-[#f2ce82]" aria-hidden="true" />
              <span>Copied Full Kit</span>
            </>
          ) : (
            <>
              <Copy className="h-3.5 w-3.5 text-[#d4af6a]" aria-hidden="true" />
              <span>Copy Complete Kit</span>
            </>
          )}
        </button>
      </div>

      {/* Tabs & Model Format Row */}
      <div className="mt-5 flex flex-wrap items-center justify-between gap-3">
        <div
          className="flex flex-wrap items-center gap-1 rounded-lg border border-[#262420] bg-[#070709] p-1"
          role="tablist"
          aria-label="Prompt categories"
        >
          {PROMPT_TABS.map((tab) => (
            <button
              key={tab.id}
              type="button"
              role="tab"
              aria-selected={activeTab === tab.id}
              onClick={() => onTabChange(tab.id)}
              className={`whitespace-nowrap shrink-0 rounded-md px-3 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                activeTab === tab.id
                  ? 'bg-[#d4af6a] text-[#070709]'
                  : 'text-[#a39b8b] hover:text-[#f0ebe1]'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        {(activeTab === '9:16' || activeTab === '16:9') && (
          <div className="flex items-center gap-2">
            <span className="text-xs text-[#a39b8b]">Format:</span>
            <div
              className="flex items-center gap-1 rounded-lg border border-[#262420] bg-[#070709] p-1"
              role="group"
              aria-label="Video generator prompt format"
            >
              {MODEL_FORMATS.map((fmt) => (
                <button
                  key={fmt.id}
                  type="button"
                  onClick={() => onModelChange(fmt.id)}
                  className={`whitespace-nowrap shrink-0 rounded-md px-2.5 py-1 text-xs font-medium transition-colors cursor-pointer ${
                    modelFormat === fmt.id
                      ? 'bg-[#262420] text-[#f2ce82]'
                      : 'text-[#a39b8b] hover:text-[#f0ebe1]'
                  }`}
                >
                  {fmt.label}
                </button>
              ))}
            </div>
          </div>
        )}
      </div>

      {/* Active Prompt Box */}
      <div className="mt-4 overflow-hidden rounded-lg border border-[#262420] bg-[#070709]">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#262420] px-4 py-3">
          <p className="text-xs text-[#a39b8b]">{currentTabMeta.helper}</p>
          <button
            type="button"
            onClick={() => void copyToClipboard(currentText, activeTab)}
            className="inline-flex items-center gap-1.5 whitespace-nowrap shrink-0 rounded-md bg-[#d4af6a] px-3 py-1.5 text-xs font-semibold text-[#070709] transition-colors hover:bg-[#f2ce82] cursor-pointer"
          >
            {copiedKey === activeTab ? (
              <>
                <Check className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Copied</span>
              </>
            ) : (
              <>
                <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Copy Prompt</span>
              </>
            )}
          </button>
        </div>

        <pre className="whitespace-pre-wrap break-words p-5 font-mono text-[13px] leading-relaxed text-[#f0ebe1] select-all">
          {currentText}
        </pre>
      </div>
    </section>
  );
}
