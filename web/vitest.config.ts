import { existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vitest/config';

// src/generated/content.ts is produced by the asset extractor from the installed
// game data and is gitignored. On a clean checkout it does not exist, so the
// suite resolves that one import to a synthetic fixture instead; when the real
// catalog is present the tests keep using it unchanged.
const generatedContent = fileURLToPath(new URL('./src/generated/content.ts', import.meta.url));
const fixtureContent = fileURLToPath(new URL('./tests/fixtures/content.ts', import.meta.url))
  // Vite aliases are matched against module ids, which use forward slashes.
  .replaceAll('\\', '/');

export default defineConfig({
  resolve: {
    alias: existsSync(generatedContent)
      ? []
      : [{ find: /^\.\/generated\/content\.js$/, replacement: fixtureContent }],
  },
  test: {
    // The suite only exercises pure logic (no DOM, no browser APIs).
    environment: 'node',
  },
});
