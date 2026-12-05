import { spawnSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const rootDir = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const backendDir = resolve(rootDir, 'backend');
const isWin = process.platform === 'win32';
const cmd = isWin ? 'mvnw.cmd' : './mvnw';
const args = process.argv.slice(2);

const result = spawnSync(cmd, args, {
  cwd: backendDir,
  stdio: 'inherit',
  shell: isWin
});

process.exit(result.status ?? 1);
