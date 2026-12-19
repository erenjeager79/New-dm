import { AlertTriangle, CheckCircle2, CircleDashed, XCircle } from 'lucide-react';
import { CHECKPOINTS, ENVIRONMENT_CHECKS, type VerificationStatus } from '../data/checkpoints';

function statusBadge(status: VerificationStatus) {
  switch (status) {
    case 'IMPLEMENTED':
      return {
        label: 'IMPLEMENTED · UNVERIFIED',
        cls: 'border-[#42D6A4]/35 bg-[#42D6A4]/10 text-[#42D6A4]',
      };
    case 'BLOCKED':
      return {
        label: 'BLOCKED',
        cls: 'border-[#F5B041]/35 bg-[#F5B041]/10 text-[#F5B041]',
      };
    case 'NOT STARTED':
      return {
        label: 'NOT STARTED',
        cls: 'border-[#64748B]/35 bg-[#64748B]/10 text-[#94A3B8]',
      };
    default:
      return {
        label: status,
        cls: 'border-[#4388FF]/35 bg-[#4388FF]/10 text-[#4388FF]',
      };
  }
}

export function CheckpointsPanel() {
  return (
    <div className="mx-auto max-w-5xl space-y-6 p-4 sm:p-6">
      <div className="rounded-lg border border-[#F5B041]/35 bg-[#F5B041]/8 p-4">
        <div className="flex items-start gap-3">
          <AlertTriangle className="mt-0.5 h-5 w-5 shrink-0 text-[#F5B041]" />
          <div>
            <h2 className="text-sm font-semibold text-[#F1F5F9]">
              Honest Verification Disclosure (Section 25)
            </h2>
            <p className="mt-1 text-[13px] leading-relaxed text-[#CBD5E1]">
              Every Android file is written in its authentic native format and exported cleanly for GitHub.
              This browser container does not include JDK 17, Gradle, or the Android SDK, so compilation,
              JUnit/<code className="font-mono text-[#F1F5F9]">MockWebServer</code> execution, APK assembly,
              and physical-device benchmarks are <strong>unverified</strong> here. Push the pack to GitHub to run{' '}
              <code className="font-mono text-[#42D6A4]">.github/workflows/android-ci.yml</code> and build real APKs.
            </p>
          </div>
        </div>
      </div>

      <section className="rounded-lg border border-[#252C3B] bg-[#151922]">
        <header className="border-b border-[#252C3B] px-4 py-3">
          <h2 className="text-sm font-semibold text-[#F1F5F9]">Toolchain Inspection</h2>
        </header>
        <ul className="divide-y divide-[#252C3B]">
          {ENVIRONMENT_CHECKS.map((item) => (
            <li key={item.tool} className="flex flex-col gap-1 px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
              <div className="flex items-center gap-2.5">
                {item.present ? (
                  <CheckCircle2 className="h-4 w-4 shrink-0 text-[#42D6A4]" />
                ) : (
                  <XCircle className="h-4 w-4 shrink-0 text-[#64748B]" />
                )}
                <span className="font-mono text-[13px] text-[#F1F5F9]">{item.tool}</span>
              </div>
              <span className="pl-6 text-xs text-[#94A3B8] sm:pl-0 sm:text-right">{item.note}</span>
            </li>
          ))}
        </ul>
      </section>

      <section className="rounded-lg border border-[#252C3B] bg-[#151922]">
        <header className="border-b border-[#252C3B] px-4 py-3">
          <h2 className="text-sm font-semibold text-[#F1F5F9]">Execution Checkpoints (A–I)</h2>
        </header>
        <div className="divide-y divide-[#252C3B]">
          {CHECKPOINTS.map((cp) => {
            const badge = statusBadge(cp.status);
            return (
              <div key={cp.id} className="flex flex-col gap-2 px-4 py-3.5 sm:flex-row sm:items-start sm:justify-between">
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    {cp.status === 'NOT STARTED' ? (
                      <CircleDashed className="h-4 w-4 shrink-0 text-[#64748B]" />
                    ) : (
                      <span className="inline-flex h-5 w-5 shrink-0 items-center justify-center rounded bg-[#090B10] font-mono text-[11px] font-semibold text-[#4388FF] ring-1 ring-[#252C3B]">
                        {cp.id}
                      </span>
                    )}
                    <h3 className="text-sm font-medium text-[#F1F5F9]">{cp.title}</h3>
                  </div>
                  <p className="mt-1 text-xs text-[#CBD5E1]">{cp.scope}</p>
                  <p className="mt-0.5 text-xs text-[#64748B]">{cp.detail}</p>
                </div>
                <span className={`w-fit shrink-0 rounded border px-2 py-0.5 font-mono text-[10px] font-semibold ${badge.cls}`}>
                  {badge.label}
                </span>
              </div>
            );
          })}
        </div>
      </section>
    </div>
  );
}
