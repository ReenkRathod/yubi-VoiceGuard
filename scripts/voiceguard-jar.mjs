import { existsSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const rootDir = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const backendDir = resolve(rootDir, 'backend');
const jarPath = resolve(backendDir, 'voiceguard-api/target/voiceguard-api-0.1.0-SNAPSHOT.jar');
const isWin = process.platform === 'win32';

if (!existsSync(jarPath)) {
  const buildResult = spawnSync(
    isWin ? 'mvnw.cmd' : './mvnw',
    ['-B', '-q', '-DskipTests', 'package'],
    { cwd: backendDir, stdio: 'inherit', shell: isWin }
  );
  if (buildResult.status !== 0) {
    process.exit(buildResult.status ?? 1);
  }
}

const args = process.argv.slice(2);
const result = spawnSync('java', ['-jar', jarPath, ...args], {
  cwd: rootDir,
  stdio: 'inherit'
});

process.exit(result.status ?? 1);
