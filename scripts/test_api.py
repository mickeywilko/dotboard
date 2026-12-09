#!/usr/bin/env python3
"""Smoke-test the Rail Data Marketplace (Darwin LDBWS) endpoints.

Fetches one departure board and pretty-prints the JSON, then (optionally)
fetches service details for the first train on that board.

Config comes from environment variables, falling back to local.properties
in the repo root (same keys the Android build uses):

    RDM_DEPARTURES_URL   rdm.departures.url
    RDM_DEPARTURES_KEY   rdm.departures.key
    RDM_SERVICE_URL      rdm.service.url
    RDM_SERVICE_KEY      rdm.service.key
    RDM_HEADER           header name for the key (default: x-apikey)

Usage:
    python scripts/test_api.py                 # board for BTN, 3 rows
    python scripts/test_api.py KGX --rows 5
    python scripts/test_api.py BTN --service   # also fetch first service's details
    python scripts/test_api.py BTN --save      # write JSON to app/src/test/resources

Stdlib only; no pip install needed.
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
TEST_RESOURCES = REPO / "app" / "src" / "test" / "resources"

ENV_TO_PROP = {
    "RDM_DEPARTURES_URL": "rdm.departures.url",
    "RDM_DEPARTURES_KEY": "rdm.departures.key",
    "RDM_SERVICE_URL": "rdm.service.url",
    "RDM_SERVICE_KEY": "rdm.service.key",
    "RDM_HEADER": "rdm.header",
}


def load_local_properties() -> dict[str, str]:
    path = REPO / "local.properties"
    props: dict[str, str] = {}
    if not path.exists():
        return props
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith(("#", "!")) or "=" not in line:
            continue
        k, v = line.split("=", 1)
        # .properties escapes ':' and '=' with backslashes (Android Studio does this for URLs)
        props[k.strip()] = v.strip().replace("\\:", ":").replace("\\=", "=")
    return props


def config(name: str, props: dict[str, str], required: bool = True) -> str | None:
    value = os.environ.get(name) or props.get(ENV_TO_PROP[name])
    if required and not value:
        sys.exit(f"Missing {name} (env var) or {ENV_TO_PROP[name]} (local.properties)")
    return value


def get_json(base_url: str, path: str, key: str, header: str, query: dict | None = None):
    url = base_url.rstrip("/") + "/" + path.lstrip("/")
    if query:
        url += "?" + urllib.parse.urlencode(query)
    # The RDM gateway returns 403 for urllib's default "Python-urllib/x.y" User-Agent.
    req = urllib.request.Request(
        url, headers={header: key, "Accept": "application/json", "User-Agent": "uk-live-trains/0.1"}
    )
    print(f"GET {url}  [{header}: ***]", file=sys.stderr)
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            body = resp.read().decode("utf-8")
            print(f"-> HTTP {resp.status} {resp.headers.get('Content-Type')}", file=sys.stderr)
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", errors="replace")[:1000]
        sys.exit(f"HTTP {e.code} {e.reason}\n{detail}")
    except urllib.error.URLError as e:
        sys.exit(f"Network error: {e.reason}")
    try:
        return json.loads(body)
    except json.JSONDecodeError:
        sys.exit(f"Response was not JSON:\n{body[:1000]}")


def summarise(board: dict) -> None:
    print(f"\n== {board.get('locationName')} ({board.get('crs')}) ==", file=sys.stderr)
    for s in board.get("trainServices") or []:
        dest = ", ".join(d.get("locationName", "?") for d in s.get("destination") or [])
        print(
            f"  {s.get('std')}  {s.get('etd'):<10} P{s.get('platform') or '-':<3} "
            f"{dest}  [{s.get('operator')}]  id={s.get('serviceID')}",
            file=sys.stderr,
        )
    if not board.get("trainServices"):
        print("  (no trainServices)", file=sys.stderr)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("crs", nargs="?", default="BTN", help="station CRS code (default BTN)")
    ap.add_argument("--rows", type=int, default=3)
    ap.add_argument("--service", action="store_true", help="also fetch GetServiceDetails for the first train")
    ap.add_argument("--save", action="store_true", help=f"save responses under {TEST_RESOURCES.relative_to(REPO)}")
    args = ap.parse_args()

    props = load_local_properties()
    header = config("RDM_HEADER", props, required=False) or "x-apikey"
    dep_url = config("RDM_DEPARTURES_URL", props)
    dep_key = config("RDM_DEPARTURES_KEY", props)

    crs = args.crs.upper()
    board = get_json(dep_url, f"GetDepartureBoard/{crs}", dep_key, header, {"numRows": args.rows})
    print(json.dumps(board, indent=2, ensure_ascii=False))
    summarise(board)

    if args.save:
        TEST_RESOURCES.mkdir(parents=True, exist_ok=True)
        out = TEST_RESOURCES / f"departures_{crs}.json"
        out.write_text(json.dumps(board, indent=2, ensure_ascii=False), encoding="utf-8")
        print(f"\nSaved {out.relative_to(REPO)}", file=sys.stderr)

    if args.service:
        services = board.get("trainServices") or []
        if not services:
            sys.exit("No services on board; cannot test GetServiceDetails")
        svc_url = config("RDM_SERVICE_URL", props)
        svc_key = config("RDM_SERVICE_KEY", props)
        sid = services[0]["serviceID"]
        detail = get_json(svc_url, f"GetServiceDetails/{urllib.parse.quote(sid, safe='')}", svc_key, header)
        print(json.dumps(detail, indent=2, ensure_ascii=False))
        if args.save:
            out = TEST_RESOURCES / "service_details.json"
            out.write_text(json.dumps(detail, indent=2, ensure_ascii=False), encoding="utf-8")
            print(f"Saved {out.relative_to(REPO)}", file=sys.stderr)


if __name__ == "__main__":
    main()
