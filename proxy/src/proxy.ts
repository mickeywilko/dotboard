/**
 * Dotboard proxy.
 *
 * Mirrors the two Rail Data Marketplace (Darwin LDBWS) calls the app makes, so the app's client
 * only needs a different base URL and key:
 *   GET /departures/GetDepartureBoard/{CRS}?numRows=N
 *   GET /service/GetServiceDetails/{serviceId}
 *
 * The app sends APP_TOKEN as x-apikey; the proxy swaps in the real RDM key. Responses are cached
 * at the edge (boards 30 s, services 2 min), so RDM usage grows with stations looked at, not users.
 * A few station codes can't be requested from RDM directly; see reserved.ts.
 */

import { RESERVED, buildReservedBoard, recentreService, splitReservedId, viaBoardPath } from "./reserved";

export interface Env {
  DEPARTURES_URL: string;
  SERVICE_URL: string;
  DEPARTURES_KEY: string;
  SERVICE_KEY: string;
  APP_TOKEN: string;
  LIMITER?: { limit(options: { key: string }): Promise<{ success: boolean }> };
}

/** What the handler needs from the runtime; swapped for fakes in tests. */
export interface Deps {
  fetch: typeof fetch;
  cache: Pick<Cache, "match" | "put">;
  waitUntil: (promise: Promise<unknown>) => void;
}

export const BOARD_TTL_SECONDS = 30;
export const SERVICE_TTL_SECONDS = 120;
export const MAX_ROWS = 10;
const USER_AGENT = "dotboard-proxy/0.1";

const CRS = /^[A-Za-z]{3}$/;
const SERVICE_ID = /^[A-Za-z0-9_+=-]{4,64}$/;

type Route =
  | { kind: "board"; crs: string; rows: number }
  | { kind: "service"; id: string };

/** Parses and validates a request path; returns an error message for anything else. */
export function route(url: URL): Route | { error: string; status: number } {
  const parts = url.pathname.split("/").filter(Boolean).map(decodeURIComponent);
  if (parts.length === 3 && parts[0] === "departures" && parts[1] === "GetDepartureBoard") {
    if (!CRS.test(parts[2])) return { error: "Invalid station code", status: 400 };
    const raw = url.searchParams.get("numRows") ?? "3";
    const rows = Number(raw);
    if (!Number.isInteger(rows) || rows < 1 || rows > MAX_ROWS) {
      return { error: `numRows must be 1 to ${MAX_ROWS}`, status: 400 };
    }
    return { kind: "board", crs: parts[2].toUpperCase(), rows };
  }
  if (parts.length === 3 && parts[0] === "service" && parts[1] === "GetServiceDetails") {
    if (!SERVICE_ID.test(parts[2])) return { error: "Invalid service ID", status: 400 };
    return { kind: "service", id: parts[2] };
  }
  return { error: "Not found", status: 404 };
}

function json(status: number, body: unknown, extra: HeadersInit = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json", ...extra },
  });
}

/** Constant-time comparison, so the token can't be guessed from response timing. */
function sameToken(a: string, b: string): boolean {
  if (a.length !== b.length || a.length === 0) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

export async function handle(request: Request, env: Env, deps: Deps): Promise<Response> {
  const url = new URL(request.url);
  if (request.method !== "GET") return json(405, { error: "Method not allowed" }, { allow: "GET" });
  if (url.pathname === "/") return json(200, { service: "dotboard-proxy", ok: true });

  if (!sameToken(request.headers.get("x-apikey") ?? "", env.APP_TOKEN ?? "")) {
    return json(401, { error: "Unauthorized" });
  }

  if (env.LIMITER) {
    const client = request.headers.get("cf-connecting-ip") ?? "unknown";
    const { success } = await env.LIMITER.limit({ key: client });
    if (!success) return json(429, { error: "Too many requests" }, { "retry-after": "60" });
  }

  const r = route(url);
  if ("error" in r) return json(r.status, { error: r.error });

  const ttl = r.kind === "board" ? BOARD_TTL_SECONDS : SERVICE_TTL_SECONDS;

  // Cache key without the client's token, so every user shares one cached copy.
  // Built from the validated route, so "btn" and "BTN" share an entry.
  const cacheKey = new Request(
    r.kind === "board"
      ? `https://cache.dotboard.internal/board/${r.crs}/${r.rows}`
      : `https://cache.dotboard.internal/service/${encodeURIComponent(r.id)}`,
  );
  const cached = await deps.cache.match(cacheKey);
  if (cached) {
    const hit = new Response(cached.body, cached);
    hit.headers.set("x-dotboard-cache", "HIT");
    return hit;
  }

  const loaded = await load(r, env, deps);
  if ("status" in loaded) return json(loaded.status, { error: loaded.error });

  const out = new Response(loaded.body, {
    status: 200,
    headers: { "content-type": "application/json", "cache-control": `public, max-age=${ttl}` },
  });
  deps.waitUntil(deps.cache.put(cacheKey, out.clone()));
  out.headers.set("x-dotboard-cache", "MISS");
  return out;
}

type Loaded = { body: string } | { status: number; error: string };

/** One upstream GET; 4xx passed through (e.g. an unknown station), other failures become 502. */
async function upstream(url: string, key: string, deps: Deps): Promise<Loaded> {
  let res: Response;
  try {
    res = await deps.fetch(url, {
      headers: { "x-apikey": key, accept: "application/json", "user-agent": USER_AGENT },
    });
  } catch {
    return { status: 502, error: "Upstream unavailable" };
  }
  if (!res.ok) {
    const status = res.status >= 400 && res.status < 500 && res.status !== 401 && res.status !== 403 ? res.status : 502;
    return { status, error: `Upstream returned ${res.status}` };
  }
  return { body: await res.text() };
}

/** Fetches the response body for a route, building boards for reserved station codes. */
async function load(r: Route, env: Env, deps: Deps): Promise<Loaded> {
  if (r.kind === "board" && RESERVED[r.crs]) {
    const parts = await Promise.all(
      RESERVED[r.crs].via.map((v) => upstream(`${env.DEPARTURES_URL}${viaBoardPath(v, r.crs)}`, env.DEPARTURES_KEY, deps)),
    );
    // A missing neighbour would silently drop trains, so fail the whole board instead.
    const failed = parts.find((p) => "status" in p);
    if (failed) return failed.status === 404 || failed.status === 400 ? { status: 502, error: failed.error } : failed;
    const boards = parts.map((p) => JSON.parse((p as { body: string }).body));
    return { body: JSON.stringify(buildReservedBoard(r.crs, boards, r.rows)) };
  }
  if (r.kind === "board") {
    return upstream(`${env.DEPARTURES_URL}/GetDepartureBoard/${r.crs}?numRows=${r.rows}`, env.DEPARTURES_KEY, deps);
  }
  const reserved = splitReservedId(r.id);
  const got = await upstream(
    `${env.SERVICE_URL}/GetServiceDetails/${encodeURIComponent(reserved?.id ?? r.id)}`,
    env.SERVICE_KEY,
    deps,
  );
  if (!reserved || "status" in got) return got;
  return { body: JSON.stringify(recentreService(reserved.target, JSON.parse(got.body))) };
}
