export {};

declare global {
  interface Window {
    TCPlayer?: (containerId: string, options: Record<string, unknown>) => unknown;
  }
}
