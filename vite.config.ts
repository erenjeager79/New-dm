import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import fs from 'fs';
import path from 'path';
import {defineConfig} from 'vite';

const ANDROID_SINGLE_FILES = [
  'AGENTS.md',
  'README.md',
  'settings.gradle.kts',
  'build.gradle.kts',
  'gradle.properties',
];

const ANDROID_DIRS = ['.github', 'gradle', 'docs', 'engine', 'app'];

const ANDROID_GITIGNORE_CONTENT = `# Gradle & Android Build Outputs
.gradle/
**/build/
local.properties
captures/
.externalNativeBuild/
.cxx/
*.apk
*.aab
*.ap_
*.dex

# Android Studio / IntelliJ
.idea/
*.iml
*.ipr
*.iws
.DS_Store

# Signing Keys & Secrets (NEVER COMMIT)
*.jks
*.keystore
keystore.properties
signing.properties
`;

function collectFilesRecursive(rootDir: string, relDir: string, out: Array<{ path: string; content: string; bytes: number }>) {
  const fullDir = path.join(rootDir, relDir);
  if (!fs.existsSync(fullDir)) return;
  for (const entry of fs.readdirSync(fullDir, { withFileTypes: true })) {
    const relPath = path.posix.join(relDir.split(path.sep).join('/'), entry.name);
    if (entry.isDirectory()) {
      collectFilesRecursive(rootDir, path.join(relDir, entry.name), out);
    } else if (entry.isFile()) {
      const fullPath = path.join(rootDir, relPath);
      const buf = fs.readFileSync(fullPath);
      out.push({ path: relPath, content: buf.toString('utf8'), bytes: buf.byteLength });
    }
  }
}

export default defineConfig(() => {
  const rootDir = __dirname;
  return {
    plugins: [
      react(),
      tailwindcss(),
      {
        name: 'virtual-flux-repo',
        resolveId(id: string) {
          if (id === 'virtual:flux-repo') return '\0virtual:flux-repo';
          return null;
        },
        load(id: string) {
          if (id !== '\0virtual:flux-repo') return null;
          const files: Array<{ path: string; content: string; bytes: number }> = [];
          files.push({
            path: '.gitignore',
            content: ANDROID_GITIGNORE_CONTENT,
            bytes: Buffer.byteLength(ANDROID_GITIGNORE_CONTENT, 'utf8'),
          });
          for (const f of ANDROID_SINGLE_FILES) {
            const fullPath = path.join(rootDir, f);
            if (fs.existsSync(fullPath)) {
              const buf = fs.readFileSync(fullPath);
              files.push({ path: f, content: buf.toString('utf8'), bytes: buf.byteLength });
            }
          }
          for (const d of ANDROID_DIRS) {
            collectFilesRecursive(rootDir, d, files);
          }
          files.sort((a, b) => a.path.localeCompare(b.path));
          return `export const REPO_FILES = ${JSON.stringify(files)};`;
        },
      },
      // Copies src/assets into dist/ so root-relative URLs like
      // "/src/assets/images/..." (e.g. generate_image output) still resolve
      // in production builds. Do not remove.
      {
        name: 'copy-unbundled-src-assets',
        apply: 'build',
        closeBundle(error?: Error): void {
          if (error) {
            return;
          }
          const distDir = path.resolve(__dirname, 'dist');
          const srcAssets = path.resolve(__dirname, 'src/assets');
          const distAssets = path.resolve(distDir, 'src/assets');
          if (fs.existsSync(distDir) && fs.existsSync(srcAssets)) {
            fs.cpSync(srcAssets, distAssets, {recursive: true, force: true});
          }
        },
      },
    ],
    // Pre-bundle pre-installed React hook libraries at boot so lazy discovery
    // with HMR disabled cannot split React across mismatched .vite/deps hashes.
    optimizeDeps: {
      include: ['react', 'react-dom', 'react-dom/client', 'lucide-react'],
    },
    resolve: {
      dedupe: ['react', 'react-dom'],
      alias: {
        '@': path.resolve(__dirname, '.'),
      },
    },
    server: {
      // HMR is disabled in AI Studio via DISABLE_HMR env var.
      // Do not modify—file watching is disabled to prevent flickering during agent edits.
      hmr: process.env.DISABLE_HMR !== 'true',
      // Disable file watching when DISABLE_HMR is true to save CPU during agent edits.
      watch: process.env.DISABLE_HMR === 'true' ? null : {},
    },
  };
});
