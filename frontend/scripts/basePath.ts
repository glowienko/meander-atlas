export function normalizeBasePath(raw?: string): string {
  const trimmed = raw?.trim() ?? "";
  if (trimmed.length === 0 || trimmed === "/") {
    return "/";
  }
  const inner = trimmed.replace(/^\/+|\/+$/g, "");
  return inner.length === 0 ? "/" : `/${inner}/`;
}
