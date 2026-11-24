/**
 * Where data comes from.
 * - "mock" (default): the in-browser demo (src/lib/seed.ts + store.ts). Static export, GitHub Pages.
 * - "api": drivehub-api. Next.js runs as a server (`pnpm build && pnpm start:server`).
 * Inlined at build time, so the choice is fixed per build.
 */
export const DATA_SOURCE: "mock" | "api" = process.env.NEXT_PUBLIC_DATA_SOURCE === "api" ? "api" : "mock";
export const USE_API = DATA_SOURCE === "api";

/** API base for the browser (CORS must allow this site's origin). */
export const PUBLIC_API_URL = (process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080/api/v1").replace(/\/$/, "");

/**
 * API base for server components; can be an internal address (in Kubernetes: http://backend:8080/api/v1).
 * Falls back to the public URL, but only if it is absolute: the server has no "current page" to resolve
 * a relative URL like "/api/v1" against. Then the local default is used, as `next build` needs a valid
 * URL to discover that API pages are rendered per request.
 */
export const SERVER_API_URL = (
  process.env.API_URL ?? (/^https?:\/\//.test(PUBLIC_API_URL) ? PUBLIC_API_URL : "http://localhost:8080/api/v1")
).replace(/\/$/, "");
