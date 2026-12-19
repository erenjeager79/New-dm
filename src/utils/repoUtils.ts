export interface RepoFile {
  path: string;
  content: string;
  bytes: number;
}

export interface FormatStat {
  ext: string;
  label: string;
  count: number;
  bytes: number;
}

export interface TreeNode {
  name: string;
  path: string;
  isDir: boolean;
  file?: RepoFile;
  children: TreeNode[];
}

export function getFileExtension(filePath: string): string {
  const base = filePath.split('/').pop() ?? filePath;
  if (base === '.gitignore') return '.gitignore';
  const idx = base.lastIndexOf('.');
  if (idx <= 0 || idx === base.length - 1) return 'other';
  return base.slice(idx).toLowerCase();
}

export function getFileBaseName(filePath: string): string {
  return filePath.split('/').pop() ?? filePath;
}

export function getMimeType(filePath: string): string {
  const ext = getFileExtension(filePath);
  switch (ext) {
    case '.kt':
    case '.kts':
    case '.toml':
    case '.properties':
    case '.pro':
    case '.gitignore':
      return 'text/plain;charset=utf-8';
    case '.xml':
      return 'application/xml;charset=utf-8';
    case '.yml':
    case '.yaml':
      return 'text/yaml;charset=utf-8';
    case '.md':
      return 'text/markdown;charset=utf-8';
    default:
      return 'text/plain;charset=utf-8';
  }
}

export function getFormatLabel(ext: string): string {
  switch (ext) {
    case '.kt':
      return 'Kotlin';
    case '.kts':
      return 'Gradle KTS';
    case '.toml':
      return 'TOML';
    case '.xml':
      return 'XML';
    case '.yml':
    case '.yaml':
      return 'YAML';
    case '.md':
      return 'Markdown';
    case '.properties':
      return 'Properties';
    case '.pro':
      return 'ProGuard';
    case '.gitignore':
      return 'Git Ignore';
    default:
      return 'Text';
  }
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function countLines(content: string): number {
  if (!content) return 0;
  return content.split('\n').length;
}

export function computeFormatStats(files: RepoFile[]): FormatStat[] {
  const map = new Map<string, FormatStat>();
  for (const f of files) {
    const ext = getFileExtension(f.path);
    const existing = map.get(ext);
    if (existing) {
      existing.count += 1;
      existing.bytes += f.bytes;
    } else {
      map.set(ext, { ext, label: getFormatLabel(ext), count: 1, bytes: f.bytes });
    }
  }
  return Array.from(map.values()).sort((a, b) => b.count - a.count || a.ext.localeCompare(b.ext));
}

export function filterFiles(files: RepoFile[], query: string, extFilter: string): RepoFile[] {
  const trimmed = query.trim().toLowerCase();
  return files.filter((file) => {
    if (extFilter !== 'all' && getFileExtension(file.path) !== extFilter) {
      return false;
    }
    if (!trimmed) return true;
    return (
      file.path.toLowerCase().includes(trimmed) ||
      file.content.toLowerCase().includes(trimmed)
    );
  });
}

export function buildFileTree(files: RepoFile[]): TreeNode[] {
  const root: TreeNode = { name: '', path: '', isDir: true, children: [] };

  for (const file of files) {
    const parts = file.path.split('/');
    let current = root;
    let builtPath = '';
    for (let i = 0; i < parts.length; i++) {
      const part = parts[i];
      builtPath = builtPath ? `${builtPath}/${part}` : part;
      const isLeaf = i === parts.length - 1;
      let existing = current.children.find((c) => c.name === part && c.isDir === !isLeaf);
      if (!existing) {
        existing = {
          name: part,
          path: builtPath,
          isDir: !isLeaf,
          file: isLeaf ? file : undefined,
          children: [],
        };
        current.children.push(existing);
      }
      current = existing;
    }
  }

  const sortNodes = (nodes: TreeNode[]) => {
    nodes.sort((a, b) => {
      if (a.isDir !== b.isDir) return a.isDir ? -1 : 1;
      return a.name.localeCompare(b.name);
    });
    for (const node of nodes) {
      if (node.isDir) sortNodes(node.children);
    }
  };

  sortNodes(root.children);
  return root.children;
}

export function collectAllDirPaths(nodes: TreeNode[]): string[] {
  const dirs: string[] = [];
  const walk = (items: TreeNode[]) => {
    for (const item of items) {
      if (item.isDir) {
        dirs.push(item.path);
        walk(item.children);
      }
    }
  };
  walk(nodes);
  return dirs;
}
