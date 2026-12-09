#!/usr/bin/env python3
"""Check every station in stations.csv against Darwin; list codes it can't serve.

Run after rebuilding stations.csv, then add any new failures to EXCLUDE in
build_stations.py. Uses the RDM departures URL and key from local.properties
(one small request per station, 8 at a time; about 2-3 minutes).
"""
import concurrent.futures as cf
import csv
import json
import re
import time
import urllib.error
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
props = (REPO / "local.properties").read_text(encoding="utf-8")


def prop(key: str) -> str:
    m = re.search(r"^" + re.escape(key) + r"=(.*)$", props, re.M)
    return m.group(1).strip() if m else ""


URL, KEY = prop("rdm.departures.url"), prop("rdm.departures.key")


def check(row: dict) -> tuple[str, str, int, str]:
    for attempt in range(5):
        req = urllib.request.Request(
            f"{URL}/GetDepartureBoard/{row['crs']}?numRows=1",
            headers={"x-apikey": KEY, "User-Agent": "dotboard-stationcheck"},
        )
        try:
            with urllib.request.urlopen(req, timeout=20) as resp:
                return row["crs"], row["name"], 200, json.load(resp).get("locationName") or ""
        except urllib.error.HTTPError as e:
            if e.code in (400, 404):  # permanent: invalid or unroutable code
                return row["crs"], row["name"], e.code, e.read()[:80].decode("utf-8", "replace")
        except Exception:
            pass
        time.sleep(2 + attempt * 3)  # rate limit or network blip: back off and retry
    return row["crs"], row["name"], -1, "no answer after retries"


def main() -> None:
    if not (URL and KEY):
        raise SystemExit("rdm.departures.url and rdm.departures.key must be set in local.properties")
    rows = list(csv.DictReader(open(REPO / "app/src/main/assets/stations.csv", encoding="utf-8")))
    with cf.ThreadPoolExecutor(8) as ex:
        results = list(ex.map(check, rows))
    # Served by the proxy from neighbouring stations (proxy/src/reserved.ts).
    bad = [r for r in results if r[2] != 200 and r[0] not in ("BIN", "CON", "PRN")]
    print(f"{len(results)} stations checked, {len(bad)} failed")
    for crs, name, code, detail in bad:
        print(f"  {crs}  {name}  ->  {code} {detail.strip()[:60]}")


if __name__ == "__main__":
    main()
