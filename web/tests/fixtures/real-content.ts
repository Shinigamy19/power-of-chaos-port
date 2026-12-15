// True when the real extracted catalog exists (npm run extract).
//
// Tests that assert real card data or the shipped asset bundles only make
// sense with the extracted content present. On a clean checkout the suite runs
// against the synthetic tests/fixtures/content.ts instead, so those tests are
// skipped with a visible reason rather than being validated against fake data.
import { existsSync } from 'node:fs';
import { join } from 'node:path';

export const hasRealContent = existsSync(join(process.cwd(), 'src', 'generated', 'content.ts'));
