import { Check, Copy, Download } from 'lucide-react';
import { useState } from 'react';
import {
  countLines,
  formatBytes,
  getFileBaseName,
  getFileExtension,
  getFormatLabel,
  getMimeType,
  type RepoFile,
} from '../utils/repoUtils';

interface CodeViewerProps {
  file: RepoFile | null;
}

export function CodeViewer({ file }: CodeViewerProps) {
  const [copied, setCopied] = useState(false);

  if (!file) {
    return (
      <div className="flex h-full items-center justify-center p-8 text-sm text-[#64748B]">
        Select a file from the repository tree to inspect or download it.
      </div>
    );
  }

  const ext = getFileExtension(file.path);
  const formatLabel = getFormatLabel(ext);
  const lines = file.content.split('\n');
  const totalLines = countLines(file.content);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(file.content);
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {
      setCopied(false);
    }
  };

  const handleDownload = () => {
    const blob = new Blob([file.content], { type: getMimeType(file.path) });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = getFileBaseName(file.path);
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  };

  return (
    <section className="flex h-full min-h-0 flex-col bg-[#090B10]" aria-label={`File viewer for ${file.path}`}>
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252C3B] bg-[#151922] px-4 py-2.5">
        <div className="min-w-0">
          <div className="flex items-center gap-2">
            <span className="truncate font-mono text-[13px] font-medium text-[#F1F5F9]">
              {file.path}
            </span>
            <span className="shrink-0 rounded border border-[#252C3B] bg-[#090B10] px-1.5 py-0.5 font-mono text-[10px] font-medium text-[#42D6A4]">
              {formatLabel}
            </span>
          </div>
          <p className="mt-0.5 font-mono text-[11px] text-[#64748B]">
            {totalLines} lines · {formatBytes(file.bytes)} · {getFileBaseName(file.path)}
          </p>
        </div>

        <div className="flex shrink-0 items-center gap-2">
          <button
            type="button"
            onClick={handleCopy}
            className="inline-flex items-center gap-1.5 rounded-md border border-[#252C3B] bg-[#1C2230] px-2.5 py-1.5 text-xs font-medium text-[#F1F5F9] transition-colors hover:border-[#4388FF]/60 hover:bg-[#232B3D] focus:outline-none focus-visible:ring-1 focus-visible:ring-[#4388FF]"
          >
            {copied ? (
              <>
                <Check className="h-3.5 w-3.5 text-[#42D6A4]" />
                <span>Copied</span>
              </>
            ) : (
              <>
                <Copy className="h-3.5 w-3.5 text-[#94A3B8]" />
                <span>Copy</span>
              </>
            )}
          </button>

          <button
            type="button"
            onClick={handleDownload}
            aria-label={`Download ${getFileBaseName(file.path)}`}
            className="inline-flex items-center gap-1.5 rounded-md border border-[#4388FF]/40 bg-[#4388FF]/15 px-2.5 py-1.5 text-xs font-medium text-[#F1F5F9] transition-colors hover:bg-[#4388FF]/25 focus:outline-none focus-visible:ring-1 focus-visible:ring-[#4388FF]"
          >
            <Download className="h-3.5 w-3.5 text-[#4388FF]" />
            <span>Download {ext === 'other' ? 'file' : ext}</span>
          </button>
        </div>
      </div>

      <div className="min-h-0 flex-1 overflow-auto">
        <table className="w-full border-collapse font-mono text-[12.5px] leading-5">
          <tbody>
            {lines.map((line, index) => (
              <tr key={index} className="hover:bg-[#151922]/70">
                <td className="w-12 select-none border-r border-[#1C2230] px-3 py-0 text-right align-top text-[#475569]">
                  {index + 1}
                </td>
                <td className="whitespace-pre px-4 py-0 text-[#E2E8F0]">
                  {line.length > 0 ? renderLine(line, ext) : ' '}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function renderLine(line: string, ext: string) {
  const trimmed = line.trimStart();
  if (
    ((ext === '.kt' || ext === '.kts') &&
      (trimmed.startsWith('//') || trimmed.startsWith('/*') || trimmed.startsWith('*') || trimmed.startsWith('*/'))) ||
    ((ext === '.yml' || ext === '.yaml' || ext === '.toml' || ext === '.properties' || ext === '.pro' || ext === '.gitignore') &&
      trimmed.startsWith('#'))
  ) {
    return <span className="text-[#64748B]">{line}</span>;
  }

  if (ext === '.md') {
    if (trimmed.startsWith('#')) return <span className="font-semibold text-[#4388FF]">{line}</span>;
    if (trimmed.startsWith('|')) return <span className="text-[#CBD5E1]">{line}</span>;
    if (trimmed.startsWith('>')) return <span className="text-[#F5B041]">{line}</span>;
    return line;
  }

  if (ext === '.kt' || ext === '.kts') {
    if (trimmed.startsWith('package ') || trimmed.startsWith('import ')) {
      const spaceIdx = line.indexOf(' ');
      return (
        <>
          <span className="text-[#4388FF]">{line.slice(0, spaceIdx)}</span>
          <span className="text-[#94A3B8]">{line.slice(spaceIdx)}</span>
        </>
      );
    }

    const parts: Array<{ text: string; cls?: string }> = [];
    const tokenRegex = /("(?:\\.|[^"\\])*")|(\b(?:package|import|class|data|sealed|enum|object|interface|fun|suspend|val|var|private|public|protected|internal|override|abstract|return|if|else|when|for|while|try|catch|finally|throw|in|is|as|true|false|null|this|super|init|companion|by|lateinit|const)\b)/g;
    let lastIndex = 0;
    let match: RegExpExecArray | null;
    while ((match = tokenRegex.exec(line)) !== null) {
      if (match.index > lastIndex) {
        parts.push({ text: line.slice(lastIndex, match.index) });
      }
      if (match[1]) {
        parts.push({ text: match[1], cls: 'text-[#42D6A4]' });
      } else if (match[2]) {
        parts.push({ text: match[2], cls: 'text-[#6FA3FF]' });
      }
      lastIndex = tokenRegex.lastIndex;
    }
    if (lastIndex < line.length) {
      parts.push({ text: line.slice(lastIndex) });
    }
    return parts.map((p, i) =>
      p.cls ? (
        <span key={i} className={p.cls}>
          {p.text}
        </span>
      ) : (
        <span key={i}>{p.text}</span>
      )
    );
  }

  return line;
}
