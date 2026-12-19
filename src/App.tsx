import JSZip from 'jszip';
import {
  Activity,
  Archive,
  FolderTree,
  GitBranch,
  PanelLeftClose,
  PanelLeftOpen,
  Search,
  X,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import { REPO_FILES } from 'virtual:flux-repo';
import { CheckpointsPanel } from './components/CheckpointsPanel';
import { CodeViewer } from './components/CodeViewer';
import { FileTree } from './components/FileTree';
import { PushGuidePanel } from './components/PushGuidePanel';
import {
  buildFileTree,
  collectAllDirPaths,
  computeFormatStats,
  filterFiles,
  formatBytes,
  type RepoFile,
} from './utils/repoUtils';

type TabKey = 'files' | 'checkpoints' | 'guide';

const DEFAULT_EXPANDED = new Set([
  '.github',
  '.github/workflows',
  'gradle',
  'gradle/wrapper',
  'docs',
  'engine',
  'app',
]);

export default function App() {
  const files: RepoFile[] = REPO_FILES;
  const formatStats = useMemo(() => computeFormatStats(files), [files]);
  const totalBytes = useMemo(() => files.reduce((sum, f) => sum + f.bytes, 0), [files]);

  const [activeTab, setActiveTab] = useState<TabKey>('files');
  const [searchQuery, setSearchQuery] = useState('');
  const [extFilter, setExtFilter] = useState<string>('all');
  const [selectedPath, setSelectedPath] = useState<string>(
    () =>
      files.find((f) => f.path.endsWith('FluxScheduler.kt'))?.path ??
      files[0]?.path ??
      ''
  );
  const [expandedDirs, setExpandedDirs] = useState<Set<string>>(DEFAULT_EXPANDED);
  const [sidebarOpen, setSidebarOpen] = useState<boolean>(() =>
    typeof window !== 'undefined' ? window.innerWidth >= 640 : true
  );
  const [isZipping, setIsZipping] = useState(false);

  const filteredFiles = useMemo(
    () => filterFiles(files, searchQuery, extFilter),
    [files, searchQuery, extFilter]
  );

  const treeNodes = useMemo(() => buildFileTree(filteredFiles), [filteredFiles]);

  const effectiveExpandedDirs = useMemo(() => {
    if (searchQuery.trim() || extFilter !== 'all') {
      return new Set(collectAllDirPaths(treeNodes));
    }
    return expandedDirs;
  }, [searchQuery, extFilter, treeNodes, expandedDirs]);

  const selectedFile = useMemo(
    () => files.find((f) => f.path === selectedPath) ?? filteredFiles[0] ?? null,
    [files, filteredFiles, selectedPath]
  );

  const handleToggleDir = (path: string) => {
    setExpandedDirs((prev) => {
      const next = new Set(prev);
      if (next.has(path)) next.delete(path);
      else next.add(path);
      return next;
    });
  };

  const handleSelectFile = (file: RepoFile) => {
    setSelectedPath(file.path);
    if (window.innerWidth < 640) {
      setSidebarOpen(false);
    }
  };

  const handleDownloadZip = async () => {
    setIsZipping(true);
    try {
      const zip = new JSZip();
      for (const file of files) {
        zip.file(file.path, file.content);
      }
      const blob = await zip.generateAsync({ type: 'blob', compression: 'DEFLATE' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'flux-engine-v5.0-android-repo.zip';
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
    } finally {
      setIsZipping(false);
    }
  };

  return (
    <div className="flex h-screen flex-col overflow-hidden bg-[#090B10] text-[#F1F5F9]">
      {/* Top Bar */}
      <header className="shrink-0 border-b border-[#252C3B] bg-[#151922] px-4 py-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex min-w-0 items-center gap-3">
            <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-[#4388FF]/15 ring-1 ring-[#4388FF]/40">
              <GitBranch className="h-4 w-4 text-[#4388FF]" />
            </div>
            <div className="min-w-0">
              <h1 className="truncate text-sm font-semibold tracking-tight text-[#F1F5F9] sm:text-[15px]">
                Flux Engine V5.0 · GitHub Pack
              </h1>
              <p className="truncate font-mono text-[11px] text-[#94A3B8]">
                {files.length} native Android files · {formatBytes(totalBytes)} · :app &amp; :engine
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={handleDownloadZip}
            disabled={isZipping}
            className="inline-flex shrink-0 items-center gap-2 rounded-md bg-[#4388FF] px-3.5 py-2 text-xs font-semibold text-white transition-colors hover:bg-[#3576EA] disabled:opacity-60 focus:outline-none focus-visible:ring-2 focus-visible:ring-[#4388FF]/60"
          >
            <Archive className="h-3.5 w-3.5" />
            <span>{isZipping ? 'Packaging ZIP...' : 'Download GitHub ZIP'}</span>
          </button>
        </div>

        {/* Navigation Tabs */}
        <nav className="mt-3 flex items-center gap-1 overflow-x-auto" aria-label="Workspace views">
          <button
            type="button"
            onClick={() => setActiveTab('files')}
            className={`inline-flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1.5 text-xs font-medium transition-colors sm:px-3 ${
              activeTab === 'files'
                ? 'bg-[#090B10] text-[#F1F5F9] ring-1 ring-[#252C3B]'
                : 'text-[#94A3B8] hover:bg-[#1C2230] hover:text-[#F1F5F9]'
            }`}
          >
            <FolderTree className="h-3.5 w-3.5 text-[#4388FF]" />
            <span className="sm:hidden">Files</span>
            <span className="hidden sm:inline">Repository Files</span>
            <span className="font-mono text-[10px] text-[#64748B]">{files.length}</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('checkpoints')}
            className={`inline-flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1.5 text-xs font-medium transition-colors sm:px-3 ${
              activeTab === 'checkpoints'
                ? 'bg-[#090B10] text-[#F1F5F9] ring-1 ring-[#252C3B]'
                : 'text-[#94A3B8] hover:bg-[#1C2230] hover:text-[#F1F5F9]'
            }`}
          >
            <Activity className="h-3.5 w-3.5 text-[#42D6A4]" />
            <span className="sm:hidden">Status</span>
            <span className="hidden sm:inline">Status &amp; Checkpoints</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('guide')}
            className={`inline-flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1.5 text-xs font-medium transition-colors sm:px-3 ${
              activeTab === 'guide'
                ? 'bg-[#090B10] text-[#F1F5F9] ring-1 ring-[#252C3B]'
                : 'text-[#94A3B8] hover:bg-[#1C2230] hover:text-[#F1F5F9]'
            }`}
          >
            <GitBranch className="h-3.5 w-3.5 text-[#94A3B8]" />
            <span className="sm:hidden">Push Guide</span>
            <span className="hidden sm:inline">GitHub Push Guide</span>
          </button>
        </nav>
      </header>

      {/* Main Content */}
      <main className="min-h-0 flex-1 overflow-hidden">
        {activeTab === 'files' && (
          <div className="relative flex h-full min-h-0">
            {/* Collapsible File Sidebar */}
            {sidebarOpen && (
              <aside className="absolute inset-0 z-20 flex w-full flex-col border-r border-[#252C3B] bg-[#151922] sm:static sm:w-[300px] sm:shrink-0">
                <div className="space-y-2.5 border-b border-[#252C3B] p-3">
                  <div className="flex items-center gap-2">
                    <div className="relative flex-1">
                      <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-[#64748B]" />
                      <input
                        type="search"
                        value={searchQuery}
                        onChange={(e) => setSearchQuery(e.target.value)}
                        placeholder="Search path or code..."
                        aria-label="Search repository files"
                        className="w-full rounded-md border border-[#252C3B] bg-[#090B10] py-1.5 pl-8 pr-7 text-xs text-[#F1F5F9] placeholder-[#64748B] focus:border-[#4388FF] focus:outline-none"
                      />
                      {searchQuery && (
                        <button
                          type="button"
                          onClick={() => setSearchQuery('')}
                          aria-label="Clear search"
                          className="absolute right-2 top-1/2 -translate-y-1/2 text-[#64748B] hover:text-[#F1F5F9]"
                        >
                          <X className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                    <button
                      type="button"
                      onClick={() => setSidebarOpen(false)}
                      aria-label="Hide file tree"
                      className="rounded-md border border-[#252C3B] bg-[#090B10] p-1.5 text-[#94A3B8] hover:text-[#F1F5F9]"
                    >
                      <PanelLeftClose className="h-3.5 w-3.5" />
                    </button>
                  </div>

                  {/* Format Filter Buttons */}
                  <div className="flex flex-wrap gap-1.5">
                    <button
                      type="button"
                      onClick={() => setExtFilter('all')}
                      className={`rounded border px-1.5 py-0.5 font-mono text-[10px] transition-colors ${
                        extFilter === 'all'
                          ? 'border-[#4388FF]/50 bg-[#4388FF]/15 text-[#F1F5F9]'
                          : 'border-[#252C3B] bg-[#090B10] text-[#94A3B8] hover:text-[#F1F5F9]'
                      }`}
                    >
                      all ({files.length})
                    </button>
                    {formatStats.map((stat) => (
                      <button
                        key={stat.ext}
                        type="button"
                        onClick={() => setExtFilter(stat.ext)}
                        className={`rounded border px-1.5 py-0.5 font-mono text-[10px] transition-colors ${
                          extFilter === stat.ext
                            ? 'border-[#42D6A4]/50 bg-[#42D6A4]/15 text-[#42D6A4]'
                            : 'border-[#252C3B] bg-[#090B10] text-[#94A3B8] hover:text-[#F1F5F9]'
                        }`}
                      >
                        {stat.ext} ({stat.count})
                      </button>
                    ))}
                  </div>
                </div>

                <div className="min-h-0 flex-1 overflow-y-auto px-2">
                  <FileTree
                    nodes={treeNodes}
                    selectedPath={selectedFile?.path ?? ''}
                    expandedDirs={effectiveExpandedDirs}
                    onToggleDir={handleToggleDir}
                    onSelectFile={handleSelectFile}
                  />
                </div>
              </aside>
            )}

            {/* Viewer Pane */}
            <div className="flex min-w-0 flex-1 flex-col">
              {!sidebarOpen && (
                <div className="border-b border-[#252C3B] bg-[#151922] px-3 py-1.5">
                  <button
                    type="button"
                    onClick={() => setSidebarOpen(true)}
                    aria-label="Show file tree"
                    className="inline-flex items-center gap-1.5 rounded border border-[#252C3B] bg-[#090B10] px-2.5 py-1 text-xs text-[#CBD5E1] hover:border-[#4388FF]/60 hover:text-[#F1F5F9]"
                  >
                    <PanelLeftOpen className="h-3.5 w-3.5 text-[#4388FF]" />
                    <span>Files ({filteredFiles.length})</span>
                  </button>
                </div>
              )}
              <div className="min-h-0 flex-1">
                <CodeViewer key={selectedFile?.path ?? 'empty'} file={selectedFile} />
              </div>
            </div>
          </div>
        )}

        {activeTab === 'checkpoints' && (
          <div className="h-full overflow-y-auto">
            <CheckpointsPanel />
          </div>
        )}

        {activeTab === 'guide' && (
          <div className="h-full overflow-y-auto">
            <PushGuidePanel formatStats={formatStats} totalFiles={files.length} />
          </div>
        )}
      </main>
    </div>
  );
}
