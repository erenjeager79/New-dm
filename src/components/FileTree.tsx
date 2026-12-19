import { ChevronDown, ChevronRight, FileCode2, FileText, Folder, FolderOpen } from 'lucide-react';
import { getFileExtension, type RepoFile, type TreeNode } from '../utils/repoUtils';

interface FileTreeProps {
  nodes: TreeNode[];
  selectedPath: string;
  expandedDirs: Set<string>;
  onToggleDir: (path: string) => void;
  onSelectFile: (file: RepoFile) => void;
}

function fileAccentColor(ext: string): string {
  switch (ext) {
    case '.kt':
      return 'text-[#4388FF]';
    case '.kts':
      return 'text-[#42D6A4]';
    case '.xml':
      return 'text-[#F5B041]';
    case '.yml':
    case '.yaml':
      return 'text-[#A78BFA]';
    case '.toml':
      return 'text-[#FB923C]';
    case '.md':
      return 'text-[#94A3B8]';
    default:
      return 'text-[#64748B]';
  }
}

function TreeRow({
  node,
  depth,
  selectedPath,
  expandedDirs,
  onToggleDir,
  onSelectFile,
}: {
  node: TreeNode;
  depth: number;
  selectedPath: string;
  expandedDirs: Set<string>;
  onToggleDir: (path: string) => void;
  onSelectFile: (file: RepoFile) => void;
}) {
  const paddingLeft = 10 + depth * 14;

  if (node.isDir) {
    const isOpen = expandedDirs.has(node.path);
    return (
      <li>
        <button
          type="button"
          onClick={() => onToggleDir(node.path)}
          aria-expanded={isOpen}
          style={{ paddingLeft }}
          className="flex w-full items-center gap-1.5 rounded-md py-1.5 pr-2 text-left text-[13px] font-medium text-[#CBD5E1] transition-colors hover:bg-[#1C2230] hover:text-[#F1F5F9] focus:outline-none focus-visible:ring-1 focus-visible:ring-[#4388FF]"
        >
          {isOpen ? (
            <ChevronDown className="h-3.5 w-3.5 shrink-0 text-[#64748B]" />
          ) : (
            <ChevronRight className="h-3.5 w-3.5 shrink-0 text-[#64748B]" />
          )}
          {isOpen ? (
            <FolderOpen className="h-3.5 w-3.5 shrink-0 text-[#4388FF]/80" />
          ) : (
            <Folder className="h-3.5 w-3.5 shrink-0 text-[#64748B]" />
          )}
          <span className="truncate font-mono text-[12px]">{node.name}</span>
        </button>
        {isOpen && node.children.length > 0 && (
          <ul className="space-y-0.5">
            {node.children.map((child) => (
              <TreeRow
                key={child.path}
                node={child}
                depth={depth + 1}
                selectedPath={selectedPath}
                expandedDirs={expandedDirs}
                onToggleDir={onToggleDir}
                onSelectFile={onSelectFile}
              />
            ))}
          </ul>
        )}
      </li>
    );
  }

  const file = node.file!;
  const isSelected = file.path === selectedPath;
  const ext = getFileExtension(file.path);
  const Icon = ext === '.md' || ext === '.gitignore' ? FileText : FileCode2;

  return (
    <li>
      <button
        type="button"
        onClick={() => onSelectFile(file)}
        aria-current={isSelected ? 'true' : undefined}
        style={{ paddingLeft: paddingLeft + 18 }}
        className={`flex w-full items-center gap-2 rounded-md py-1.5 pr-2 text-left transition-colors focus:outline-none focus-visible:ring-1 focus-visible:ring-[#4388FF] ${
          isSelected
            ? 'bg-[#4388FF]/15 text-[#F1F5F9] ring-1 ring-inset ring-[#4388FF]/40'
            : 'text-[#94A3B8] hover:bg-[#1C2230] hover:text-[#F1F5F9]'
        }`}
      >
        <Icon className={`h-3.5 w-3.5 shrink-0 ${fileAccentColor(ext)}`} />
        <span className="truncate font-mono text-[12px]">{node.name}</span>
      </button>
    </li>
  );
}

export function FileTree({
  nodes,
  selectedPath,
  expandedDirs,
  onToggleDir,
  onSelectFile,
}: FileTreeProps) {
  if (nodes.length === 0) {
    return (
      <div className="px-3 py-8 text-center text-xs text-[#64748B]">
        No matching repository files.
      </div>
    );
  }

  return (
    <ul className="space-y-0.5 py-2" role="tree" aria-label="Android repository files">
      {nodes.map((node) => (
        <TreeRow
          key={node.path}
          node={node}
          depth={0}
          selectedPath={selectedPath}
          expandedDirs={expandedDirs}
          onToggleDir={onToggleDir}
          onSelectFile={onSelectFile}
        />
      ))}
    </ul>
  );
}
