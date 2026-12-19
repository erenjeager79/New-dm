import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildFileTree,
  computeFormatStats,
  countLines,
  filterFiles,
  formatBytes,
  getFileExtension,
  getFormatLabel,
  getMimeType,
  type RepoFile,
} from './repoUtils';

const SAMPLE_FILES: RepoFile[] = [
  { path: 'engine/src/main/kotlin/dev/flux/engine/scheduler/FluxScheduler.kt', content: 'class FluxScheduler {}', bytes: 22 },
  { path: 'gradle/libs.versions.toml', content: '[versions]\nokhttp = "4.12.0"', bytes: 27 },
  { path: '.github/workflows/android-ci.yml', content: 'name: CI', bytes: 8 },
  { path: '.gitignore', content: '*.apk', bytes: 5 },
  { path: 'app/src/main/AndroidManifest.xml', content: '<manifest/>', bytes: 11 },
  { path: 'settings.gradle.kts', content: 'rootProject.name = "FluxEngine"', bytes: 31 },
];

test('getFileExtension detects native formats including dotfiles', () => {
  assert.equal(getFileExtension('.gitignore'), '.gitignore');
  assert.equal(getFileExtension('settings.gradle.kts'), '.kts');
  assert.equal(getFileExtension('app/src/main/AndroidManifest.xml'), '.xml');
  assert.equal(getFileExtension('.github/workflows/android-ci.yml'), '.yml');
  assert.equal(getFileExtension('gradle/libs.versions.toml'), '.toml');
  assert.equal(getFileExtension('FluxScheduler.kt'), '.kt');
});

test('getFormatLabel and getMimeType map extensions cleanly', () => {
  assert.equal(getFormatLabel('.kt'), 'Kotlin');
  assert.equal(getFormatLabel('.kts'), 'Gradle KTS');
  assert.equal(getMimeType('AndroidManifest.xml'), 'application/xml;charset=utf-8');
  assert.equal(getMimeType('android-ci.yml'), 'text/yaml;charset=utf-8');
});

test('computeFormatStats aggregates counts and bytes', () => {
  const stats = computeFormatStats(SAMPLE_FILES);
  assert.equal(stats.length, 6);
  const kt = stats.find((s) => s.ext === '.kt');
  assert.equal(kt?.count, 1);
  assert.equal(kt?.bytes, 22);
});

test('filterFiles filters by extension and text query', () => {
  assert.equal(filterFiles(SAMPLE_FILES, '', '.kt').length, 1);
  assert.equal(filterFiles(SAMPLE_FILES, 'okhttp', 'all').length, 1);
  assert.equal(filterFiles(SAMPLE_FILES, 'manifest', '.kt').length, 0);
  assert.equal(filterFiles(SAMPLE_FILES, 'manifest', '.xml').length, 1);
});

test('buildFileTree sorts directories before files', () => {
  const tree = buildFileTree(SAMPLE_FILES);
  assert.equal(tree[0].isDir, true);
  assert.equal(tree[tree.length - 1].isDir, false);
  const names = tree.map((n) => n.name);
  assert.ok(names.includes('.gitignore'));
  assert.ok(names.includes('settings.gradle.kts'));
  assert.ok(names.includes('engine'));
});

test('formatBytes and countLines handle edge cases', () => {
  assert.equal(formatBytes(512), '512 B');
  assert.equal(formatBytes(2048), '2.0 KB');
  assert.equal(countLines(''), 0);
  assert.equal(countLines('a\nb\nc'), 3);
});
