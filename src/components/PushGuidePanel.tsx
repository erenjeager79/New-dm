import { Check, Copy, GitBranch, ShieldCheck } from 'lucide-react';
import { useState } from 'react';
import type { FormatStat } from '../utils/repoUtils';

interface PushGuidePanelProps {
  formatStats: FormatStat[];
  totalFiles: number;
}

const PUSH_COMMANDS = `unzip flux-engine-v5.0-android-repo.zip -d flux-engine
cd flux-engine

# Optional one-time wrapper JAR generation (requires local Gradle 8.11.1 + JDK 17)
gradle wrapper --gradle-version 8.11.1

git init -b main
git add .
git commit -m "feat: initial Flux Engine V5.0 Android repository"
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main`;

const CI_COMMANDS = `./gradlew :engine:test
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
./gradlew :app:assembleBenchmark`;

function CopyBlock({ title, code }: { title: string; code: string }) {
  const [copied, setCopied] = useState(false);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(code);
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {
      setCopied(false);
    }
  };

  return (
    <div className="overflow-hidden rounded-lg border border-[#252C3B] bg-[#090B10]">
      <div className="flex items-center justify-between border-b border-[#252C3B] bg-[#151922] px-3.5 py-2">
        <span className="text-xs font-medium text-[#CBD5E1]">{title}</span>
        <button
          type="button"
          onClick={handleCopy}
          className="inline-flex items-center gap-1 rounded px-2 py-1 text-[11px] font-medium text-[#94A3B8] transition-colors hover:bg-[#1C2230] hover:text-[#F1F5F9]"
        >
          {copied ? <Check className="h-3 w-3 text-[#42D6A4]" /> : <Copy className="h-3 w-3" />}
          <span>{copied ? 'Copied' : 'Copy'}</span>
        </button>
      </div>
      <pre className="overflow-x-auto p-4 font-mono text-[12px] leading-relaxed text-[#E2E8F0]">
        {code}
      </pre>
    </div>
  );
}

export function PushGuidePanel({ formatStats, totalFiles }: PushGuidePanelProps) {
  return (
    <div className="mx-auto max-w-4xl space-y-6 p-4 sm:p-6">
      <div className="rounded-lg border border-[#252C3B] bg-[#151922] p-5">
        <div className="flex items-start gap-3">
          <GitBranch className="mt-0.5 h-5 w-5 shrink-0 text-[#4388FF]" />
          <div>
            <h2 className="text-base font-semibold text-[#F1F5F9]">
              Push Clean Android Files to GitHub
            </h2>
            <p className="mt-1 text-sm leading-relaxed text-[#94A3B8]">
              The exported <code className="font-mono text-[#F1F5F9]">flux-engine-v5.0-android-repo.zip</code>{' '}
              contains strictly the <strong>{totalFiles}</strong> Android repository files in their native formats —
              no web wrapper files (<code className="font-mono text-[#CBD5E1]">src/</code>,{' '}
              <code className="font-mono text-[#CBD5E1]">package.json</code>,{' '}
              <code className="font-mono text-[#CBD5E1]">vite.config.ts</code>) are included.
            </p>
          </div>
        </div>

        <div className="mt-4 flex flex-wrap gap-2">
          {formatStats.map((stat) => (
            <div
              key={stat.ext}
              className="rounded border border-[#252C3B] bg-[#090B10] px-2.5 py-1 font-mono text-[11px] text-[#CBD5E1]"
            >
              <span className="text-[#42D6A4]">{stat.ext}</span>
              <span className="ml-1.5 text-[#64748B]">×{stat.count}</span>
            </div>
          ))}
        </div>
      </div>

      <CopyBlock title="1. Extract ZIP & Push to GitHub" code={PUSH_COMMANDS} />

      <CopyBlock title="2. Local Gradle Verification Commands (JDK 17 + Android SDK)" code={CI_COMMANDS} />

      <div className="rounded-lg border border-[#252C3B] bg-[#151922] p-4">
        <div className="flex items-start gap-3">
          <ShieldCheck className="mt-0.5 h-5 w-5 shrink-0 text-[#42D6A4]" />
          <div className="space-y-1.5 text-[13px] text-[#CBD5E1]">
            <h3 className="font-semibold text-[#F1F5F9]">Automated CI Artifacts & Security</h3>
            <p className="text-[#94A3B8]">
              Once pushed to <code className="font-mono text-[#F1F5F9]">main</code>, GitHub Actions runs{' '}
              <code className="font-mono text-[#42D6A4]">.github/workflows/android-ci.yml</code> using{' '}
              <code className="font-mono text-[#F1F5F9]">gradle/actions/setup-gradle@v4</code> (Gradle 8.11.1),
              so CI works even before <code className="font-mono text-[#F1F5F9]">gradle-wrapper.jar</code> is committed.
            </p>
            <p className="text-[#94A3B8]">
              Uploaded artifacts: <code className="font-mono text-[#F1F5F9]">flux-engine-debug-apk</code>,{' '}
              <code className="font-mono text-[#F1F5F9]">flux-engine-benchmark-apk</code> (with{' '}
              <code className="font-mono text-[#F1F5F9]">SHA256SUMS.txt</code>), and{' '}
              <code className="font-mono text-[#F1F5F9]">engine-test-reports</code>.
              No signing keystores or secrets are included in the repository.
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}
