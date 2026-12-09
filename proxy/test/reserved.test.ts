import { describe, expect, it } from "vitest";
import { handle, type Deps, type Env } from "../src/proxy";
import { buildReservedBoard, recentreService, splitReservedId } from "../src/reserved";

// Shapes follow real GetDepBoardWithDetails responses for NOT and GRA filtered to BIN.
const cp = (crs: string, st: string, extra: Record<string, unknown> = {}) => ({ locationName: crs, crs, st, et: "On time", at: null, isCancelled: false, ...extra });

const fromNottingham = {
  generatedAt: "2026-12-09T17:45:51.1+00:00",
  trainServices: [
    {
      serviceID: "11491850NTNG____", std: "17:45", etd: "17:56", platform: "4", operator: "East Midlands Railway",
      destination: [{ locationName: "Skegness", crs: "SKG" }],
      subsequentCallingPoints: [{ callingPoint: [cp("NET", "17:50"), cp("RDF", "17:56"), cp("BIN", "18:02", { et: "18:13" }), cp("SKG", "19:30")] }],
    },
    {
      serviceID: "11491851NTNG____", std: "18:45", etd: "On time", platform: "4", operator: "East Midlands Railway",
      destination: [{ locationName: "Skegness", crs: "SKG" }],
      subsequentCallingPoints: [{ callingPoint: [cp("BIN", "19:00"), cp("SKG", "20:30")] }],
    },
  ],
};
const fromGrantham = {
  generatedAt: "2026-12-09T17:45:51.2+00:00",
  trainServices: [
    { // already called at Bingham: must be left out
      serviceID: "11491830GTHM____", std: "16:49", etd: "17:17", platform: "1",
      destination: [{ locationName: "Nottingham", crs: "NOT" }],
      subsequentCallingPoints: [{ callingPoint: [cp("BIN", "17:09", { et: null, at: "17:36" }), cp("NOT", "17:25")] }],
    },
    {
      serviceID: "11491832GTHM____", std: "18:53", etd: "On time", platform: "1",
      destination: [{ locationName: "Nottingham", crs: "NOT" }],
      subsequentCallingPoints: [{ callingPoint: [cp("ASK", "19:02"), cp("BIN", "19:10", { isCancelled: true, et: "Cancelled" }), cp("NOT", "19:25")] }],
    },
  ],
};

describe("buildReservedBoard", () => {
  it("lists trains still to call, in time order, with this station's times", () => {
    const b = buildReservedBoard("BIN", [fromNottingham, fromGrantham], 10) as any;
    expect(b.locationName).toBe("Bingham");
    expect(b.crs).toBe("BIN");
    expect(b.trainServices.map((s: any) => [s.serviceID, s.std, s.etd, s.platform])).toEqual([
      ["BIN-11491850NTNG____", "18:02", "18:13", null],
      ["BIN-11491851NTNG____", "19:00", "On time", null],
      ["BIN-11491832GTHM____", "19:10", "Cancelled", null],
    ]);
    expect(b.trainServices[2].isCancelled).toBe(true);
    expect(b.trainServices[0].destination[0].locationName).toBe("Skegness");
    expect(b.trainServices[0].subsequentCallingPoints).toBeUndefined();
  });

  it("limits rows and orders across midnight", () => {
    expect((buildReservedBoard("BIN", [fromNottingham, fromGrantham], 1) as any).trainServices).toHaveLength(1);
    const late = {
      generatedAt: "2026-12-09T23:50:00+00:00",
      trainServices: [
        { serviceID: "B", subsequentCallingPoints: [{ callingPoint: [cp("BIN", "00:10")] }] },
        { serviceID: "A", subsequentCallingPoints: [{ callingPoint: [cp("BIN", "23:55")] }] },
      ],
    };
    expect((buildReservedBoard("BIN", [late], 5) as any).trainServices.map((s: any) => s.std)).toEqual(["23:55", "00:10"]);
  });
});

describe("recentreService", () => {
  const details = {
    locationName: "Nottingham", crs: "NOT", std: "17:45", etd: "17:56", atd: null, platform: "4",
    previousCallingPoints: null,
    subsequentCallingPoints: [{ callingPoint: [cp("NET", "17:50"), cp("BIN", "18:02", { et: "18:13" }), cp("SKG", "19:30")] }],
  };

  it("makes the reserved station the current stop", () => {
    const d = recentreService("BIN", details) as any;
    expect([d.locationName, d.crs, d.std, d.etd, d.platform]).toEqual(["BIN", "BIN", "18:02", "18:13", null]);
    expect(d.subsequentCallingPoints[0].callingPoint.map((c: any) => c.crs)).toEqual(["SKG"]);
    expect(d.previousCallingPoints[0].callingPoint.map((c: any) => c.crs)).toEqual(["NOT", "NET"]);
  });

  it("leaves details alone when the station isn't on the route", () => {
    expect(recentreService("CON", details)).toBe(details);
  });

  it("recognises only reserved prefixes", () => {
    expect(splitReservedId("BIN-11491850NTNG____")).toEqual({ target: "BIN", id: "11491850NTNG____" });
    expect(splitReservedId("BTN-11491850NTNG____")).toBeNull();
    expect(splitReservedId("11491850NTNG____")).toBeNull();
  });
});

describe("handle with a reserved code", () => {
  const env: Env = {
    DEPARTURES_URL: "https://rdm.example/dep", SERVICE_URL: "https://rdm.example/svc",
    DEPARTURES_KEY: "dep-key", SERVICE_KEY: "svc-key", APP_TOKEN: "t",
  };
  function deps(answer: (url: string) => Response) {
    const calls: string[] = [];
    const d: Deps = {
      fetch: (async (u: RequestInfo | URL) => { calls.push(String(u)); return answer(String(u)); }) as typeof fetch,
      cache: { match: async () => undefined, put: async () => {} } as unknown as Deps["cache"],
      waitUntil: () => {},
    };
    return { d, calls };
  }
  const req = (p: string) => new Request(`https://x${p}`, { headers: { "x-apikey": "t" } });

  it("builds the board from both neighbours instead of asking for BIN", async () => {
    const { d, calls } = deps((u) => new Response(JSON.stringify(u.includes("/NOT?") ? fromNottingham : fromGrantham)));
    const res = await handle(req("/departures/GetDepartureBoard/bin?numRows=3"), env, d);
    expect(res.status).toBe(200);
    expect(((await res.json()) as any).trainServices).toHaveLength(3);
    expect(calls.sort()).toEqual([
      "https://rdm.example/dep/GetDepBoardWithDetails/GRA?filterCrs=BIN&filterType=to&numRows=10&timeOffset=-45&timeWindow=120",
      "https://rdm.example/dep/GetDepBoardWithDetails/NOT?filterCrs=BIN&filterType=to&numRows=10&timeOffset=-45&timeWindow=120",
    ]);
    expect(calls.some((c) => c.includes("/BIN"))).toBe(false);
  });

  it("fails the board if a neighbour fails, rather than silently missing trains", async () => {
    const { d } = deps((u) => (u.includes("/GRA?") ? new Response("down", { status: 503 }) : new Response(JSON.stringify(fromNottingham))));
    expect((await handle(req("/departures/GetDepartureBoard/BIN"), env, d)).status).toBe(502);
  });

  it("fetches the real service and re-centres it", async () => {
    const { d, calls } = deps(() => new Response(JSON.stringify({
      locationName: "Nottingham", crs: "NOT", std: "17:45",
      subsequentCallingPoints: [{ callingPoint: [cp("BIN", "18:02"), cp("SKG", "19:30")] }],
    })));
    const res = await handle(req("/service/GetServiceDetails/BIN-11491850NTNG____"), env, d);
    expect(calls).toEqual(["https://rdm.example/svc/GetServiceDetails/11491850NTNG____"]);
    expect(((await res.json()) as any).crs).toBe("BIN");
  });
});
