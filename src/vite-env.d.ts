/// <reference types="vite/client" />

declare module 'virtual:flux-repo' {
  export interface VirtualRepoFile {
    path: string;
    content: string;
    bytes: number;
  }
  export const REPO_FILES: VirtualRepoFile[];
}
