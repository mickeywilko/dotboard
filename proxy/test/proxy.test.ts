import { describe, expect, it } from "vitest";
import { handle, route, type Deps, type Env } from "../src/proxy";

const env: Env = {
  DEPARTURES_URL: "https://rdm.example/dep",
  SERVICE_URL: "https://rdm.example/svc",
  DEPARTURES_KEY: "dep-key",
  SERVICE_KEY: "svc-key",
  APP_TOKEN: "app-token",
};

/** Fake upstream + in-memory cache; records upstream calls. */
function fakes(upstream: (url: string, key: string) => Response = () => new Response('{"ok":true}')) {
  const calls: { url: string; key: string }[] = [];
  const store = new Map<string, Response>();
  const pending: Promise<unknown>[] = [];
  const deps: Deps = {
    fetch: (async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const key = new Headers(init?.headers).get("x-apikey") ?? "";
      calls.push({ url, key });
      return upstream(url, key);
    }) as typeof fetch,
    cache: {
      match: async (req: RequestInfo | URL) => store.get(new Request(req).url)?.clone(),
      put: async (req: RequestInfo | URL, res: Response) => { store.set(new Request(req).url, res); },
    } as Deps["cache"],
    waitUntil: (p) => { pending.push(p); },
  };
  return { deps, calls, settle: () => Promise.all(pending) };
}

const get = (path: string, token = "app-token") =>
  new Request(`https://dotboard.example${path}`, { headers: { "x-apikey": token } });

describe("route", () => {
  it("accepts the two app calls and normalises the station code", () => {
    expect(route(new URL("https://x/departures/GetDepartureBoard/btn?numRows=10"))).toEqual({ kind: "board", crs: "BTN", rows: 10 });
    expect(route(new URL("https://x/departures/GetDepartureBoard/BTN"))).toEqual({ kind: "board", crs: "BTN", rows: 3 });
    expect(route(new URL("https://x/service/GetServiceDetails/11497765BRGHTN__"))).toEqual({ kind: "service", id: "11497765BRGHTN__" });
  });

  it("rejects bad input before it reaches RDM", () => {
    expect(route(new URL("https://x/departures/GetDepartureBoard/BRIGHTON"))).toMatchObject({ status: 400 });
    expect(route(new URL("https://x/departures/GetDepartureBoard/BTN?numRows=11"))).toMatchObject({ status: 400 });
    expect(route(new URL("https://x/departures/GetDepartureBoard/BTN?numRows=0"))).toMatchObject({ status: 400 });
    expect(route(new URL("https://x/service/GetServiceDetails/..%2F..%2Fsecret"))).toMatchObject({ status: 400 });
    expect(route(new URL("https://x/anything/else"))).toMatchObject({ status: 404 });
  });
});

describe("handle", () => {
  it("needs the app token", async () => {
    const { deps, calls } = fakes();
    expect((await handle(get("/departures/GetDepartureBoard/BTN", "wrong"), env, deps)).status).toBe(401);
    expect((await handle(get("/departures/GetDepartureBoard/BTN", ""), env, deps)).status).toBe(401);
    expect(calls).toHaveLength(0);
  });

  it("swaps in the real key for each product", async () => {
    const { deps, calls } = fakes();
    await handle(get("/departures/GetDepartureBoard/btn?numRows=10"), env, deps);
    await handle(get("/service/GetServiceDetails/11497765BRGHTN__"), env, deps);
    expect(calls).toEqual([
      { url: "https://rdm.example/dep/GetDepartureBoard/BTN?numRows=10", key: "dep-key" },
      { url: "https://rdm.example/svc/GetServiceDetails/11497765BRGHTN__", key: "svc-key" },
    ]);
  });

  it("serves repeat requests from the cache, shared across users", async () => {
    const { deps, calls, settle } = fakes();
    const first = await handle(get("/departures/GetDepartureBoard/BTN?numRows=3"), env, deps);
    await settle();
    const second = await handle(get("/departures/GetDepartureBoard/btn?numRows=3"), env, deps);
    expect(first.headers.get("x-dotboard-cache")).toBe("MISS");
    expect(second.headers.get("x-dotboard-cache")).toBe("HIT");
    expect(await second.json()).toEqual({ ok: true });
    expect(calls).toHaveLength(1);
  });

  it("doesn't cache failures and hides upstream auth errors", async () => {
    const { deps, calls, settle } = fakes(() => new Response("nope", { status: 403 }));
    expect((await handle(get("/departures/GetDepartureBoard/BTN"), env, deps)).status).toBe(502);
    await settle();
    await handle(get("/departures/GetDepartureBoard/BTN"), env, deps);
    expect(calls).toHaveLength(2);
  });

  it("applies the rate limit per client", async () => {
    const { deps } = fakes();
    const limited: Env = { ...env, LIMITER: { limit: async () => ({ success: false }) } };
    expect((await handle(get("/departures/GetDepartureBoard/BTN"), limited, deps)).status).toBe(429);
  });

  it("answers a health check without a token and refuses other methods", async () => {
    const { deps } = fakes();
    expect((await handle(new Request("https://dotboard.example/"), env, deps)).status).toBe(200);
    const post = new Request("https://dotboard.example/departures/GetDepartureBoard/BTN", { method: "POST" });
    expect((await handle(post, env, deps)).status).toBe(405);
  });
});
