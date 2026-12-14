// Minimal ambient declarations for the Node built-ins used by the file-based
// asset tests. `@types/node` is not a dependency of this project, so the root
// `tsc --noEmit` (npm run build) otherwise fails on every `node:fs` import.
// These shims cover only the narrow API surface the tests actually call;
// the runtime is always real Node under Vitest.

declare module 'node:fs' {
  export function readFileSync(path: string, encoding: string): string;
  export function existsSync(path: string): boolean;
  export function readdirSync(
    path: string,
    options?: { withFileTypes?: boolean },
  ): Array<{ name: string; isDirectory(): boolean; isFile(): boolean }>;
}

declare module 'node:path' {
  export function join(...parts: string[]): string;
  export function resolve(...parts: string[]): string;
}

declare const process: { cwd(): string };
