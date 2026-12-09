/**
 * Stations Darwin can't be asked about directly.
 *
 * RDM's LDBWS REST API puts the station code in the URL path, and its web server treats a few
 * codes as reserved names ("BIN" is a hidden folder, "CON" and "PRN" are old DOS device names),
 * answering 404 however they're written. For those stations the proxy builds the board from
 * neighbouring stations instead: it asks each neighbour for its departures that go on to call at
 * the station (filterCrs), then takes the station's own times from each train's calling points.
 * Every train calling there passes at least one of the listed neighbours first.
 *
 * Trains on such a board get the service ID "{CRS}-{real ID}", so a later service-details request
 * can show the train's calling points from that station onward, as for any other station.
 */

export interface ReservedStation {
  name: string;
  /** Stations every train calling here passes first: one on each side of the line. */
  via: string[];
}

export const RESERVED: Record<string, ReservedStation> = {
  BIN: { name: "Bingham", via: ["NOT", "GRA"] }, // Nottingham, Grantham
  CON: { name: "Connel Ferry", via: ["OBN", "CNR"] }, // Oban, Crianlarich
  PRN: { name: "Parton", via: ["WTH", "WKG"] }, // Whitehaven, Workington
};

/** Neighbour boards look back this far, to catch trains already on their way. */
export const VIA_TIME_OFFSET = -45;
export const VIA_TIME_WINDOW = 120;
export const VIA_ROWS = 10;

/** Upstream path (after the departures base URL) for one neighbour's board. */
export function viaBoardPath(via: string, target: string): string {
  return (
    `/GetDepBoardWithDetails/${via}?filterCrs=${target}&filterType=to&numRows=${VIA_ROWS}` +
    `&timeOffset=${VIA_TIME_OFFSET}&timeWindow=${VIA_TIME_WINDOW}`
  );
}

// Loose shapes of the Darwin JSON we read; everything else is passed through untouched.
interface CallingPoint {
  locationName?: string;
  crs?: string;
  st?: string | null;
  et?: string | null;
  at?: string | null;
  isCancelled?: boolean;
  [k: string]: unknown;
}
interface CallingPointList {
  callingPoint?: CallingPoint[] | null;
  [k: string]: unknown;
}
interface BoardService {
  serviceID?: string;
  isCancelled?: boolean;
  subsequentCallingPoints?: CallingPointList[] | null;
  [k: string]: unknown;
}
interface Board {
  generatedAt?: string;
  trainServices?: BoardService[] | null;
  [k: string]: unknown;
}
interface ServiceDetails {
  locationName?: string;
  crs?: string;
  std?: string | null;
  etd?: string | null;
  atd?: string | null;
  platform?: string | null;
  previousCallingPoints?: CallingPointList[] | null;
  subsequentCallingPoints?: CallingPointList[] | null;
  [k: string]: unknown;
}

function minutes(hhmm: string | null | undefined): number | null {
  const m = /^(\d{2}):(\d{2})$/.exec(hhmm ?? "");
  return m ? Number(m[1]) * 60 + Number(m[2]) : null;
}

/** "HH:MM" local UK time from Darwin's generatedAt ("2026-12-09T17:45:51.1+00:00"). */
function clock(generatedAt: string | undefined): number | null {
  const m = /T(\d{2}):(\d{2})/.exec(generatedAt ?? "");
  return m ? Number(m[1]) * 60 + Number(m[2]) : null;
}

/** Builds a departure board for `target` from its neighbours' filtered boards. */
export function buildReservedBoard(target: string, boards: Board[], rows: number): Record<string, unknown> {
  const station = RESERVED[target];
  const now = clock(boards.find((b) => b.generatedAt)?.generatedAt);
  const seen = new Set<string>();
  const out: { sortKey: number; service: Record<string, unknown> }[] = [];

  for (const board of boards) {
    for (const s of board.trainServices ?? []) {
      if (!s.serviceID || seen.has(s.serviceID)) continue;
      const cp = (s.subsequentCallingPoints ?? [])
        .flatMap((l) => l.callingPoint ?? [])
        .find((c) => c.crs === target);
      if (!cp || cp.at) continue; // doesn't call here, or has already been and gone
      const st = minutes(cp.st);
      if (st === null) continue;
      seen.add(s.serviceID);

      const cancelled = Boolean(s.isCancelled || cp.isCancelled);
      const { subsequentCallingPoints: _drop, previousCallingPoints: _drop2, ...rest } = s;
      out.push({
        // Order by time from now; anything up to 2 hours "behind" counts as earlier today.
        sortKey: now === null ? st : (st - now + 1440 + 120) % 1440,
        service: {
          ...rest,
          serviceID: `${target}-${s.serviceID}`,
          std: cp.st,
          etd: cancelled ? "Cancelled" : (cp.et ?? "On time"),
          platform: null, // only known for the neighbour, not this station
          isCancelled: cancelled,
        },
      });
    }
  }

  out.sort((a, b) => a.sortKey - b.sortKey);
  return {
    generatedAt: boards.find((b) => b.generatedAt)?.generatedAt,
    locationName: station?.name ?? target,
    crs: target,
    platformAvailable: false,
    areServicesAvailable: true,
    trainServices: out.slice(0, rows).map((o) => o.service),
  };
}

/** "BIN-1234NTNG____" -> { target: "BIN", id: "1234NTNG____" }; null for an ordinary ID. */
export function splitReservedId(id: string): { target: string; id: string } | null {
  const m = /^([A-Z]{3})-(.+)$/.exec(id);
  return m && RESERVED[m[1]] ? { target: m[1], id: m[2] } : null;
}

/**
 * Re-centres service details fetched at a neighbour onto `target`: stops up to `target` become
 * previous calling points and only the stops after it remain subsequent.
 */
export function recentreService(target: string, d: ServiceDetails): ServiceDetails {
  const lists = d.subsequentCallingPoints ?? [];
  const li = lists.findIndex((l) => (l.callingPoint ?? []).some((c) => c.crs === target));
  if (li < 0) return d;
  const points = lists[li].callingPoint ?? [];
  const i = points.findIndex((c) => c.crs === target);
  const here = points[i];

  const neighbour: CallingPoint = {
    locationName: d.locationName,
    crs: d.crs,
    st: d.std ?? null,
    et: d.etd ?? null,
    at: d.atd ?? null,
    isCancelled: false,
  };
  const before = [
    ...(d.previousCallingPoints ?? []).flatMap((l) => l.callingPoint ?? []),
    neighbour,
    ...points.slice(0, i),
  ];
  return {
    ...d,
    locationName: here.locationName ?? RESERVED[target]?.name ?? target,
    crs: target,
    std: here.st ?? null,
    etd: here.isCancelled ? "Cancelled" : (here.et ?? "On time"),
    atd: here.at ?? null,
    platform: null,
    previousCallingPoints: [{ callingPoint: before }],
    subsequentCallingPoints: lists.map((l, k) => (k === li ? { ...l, callingPoint: points.slice(i + 1) } : l)),
  };
}
