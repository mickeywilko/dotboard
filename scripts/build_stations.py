#!/usr/bin/env python3
"""Build app/src/main/assets/stations.csv (crs,name,lat,lon) from NaPTAN.

Source: the DfT NaPTAN API, ATCO area 910 (National Rail), XML format.
The XML (unlike the CSV export) carries each station's CRS code in
StopClassification/OffStreet/Rail/AnnotatedRailRef/CrsRef.

    python scripts/build_stations.py                   # download and build
    python scripts/build_stations.py --input rail.xml  # build from a saved file

If the download fails, fetch this URL in a browser and pass the file with --input:
    https://naptan.api.dft.gov.uk/v1/access-nodes?atcoAreaCodes=910&dataFormat=xml

Most records already include WGS84 lat/lon. Where only an OSGB36 easting/northing
is given, it is converted to WGS84 (Helmert transform, accurate to a few metres,
which is plenty for "nearest station").

Stdlib only.
"""
from __future__ import annotations

import argparse
import csv
import io
import math
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

URL = "https://naptan.api.dft.gov.uk/v1/access-nodes?atcoAreaCodes=910&dataFormat=xml"
REPO = Path(__file__).resolve().parent.parent
OUT = REPO / "app" / "src" / "main" / "assets" / "stations.csv"
NS = {"n": "http://www.naptan.org.uk/"}

# "Brighton Rail Station" -> "Brighton"; "Coombe Junction Halt (Rail Station)" -> "Coombe Junction Halt"
# CRS codes NaPTAN lists but Darwin can't serve, found by scripts/check_stations.py. Listing
# them would only ever show "Unavailable" in the app.
EXCLUDE = {
    # Second codes for parts of stations already listed under their main code.
    "SPL": "St Pancras low level (use STP)",
    "GCL": "Glasgow Central low level (use GLC)",
    "GQL": "Glasgow Queen Street low level (use GLQ)",
    "LVL": "Liverpool Lime Street low level (use LIV)",
    "REL": "Retford low level (use RET)",
    "TAH": "Tamworth high level (use TAM)",
    "LIF": "Lichfield Trent Valley high level (use LTV)",
    "ABX": "Abbey Wood Elizabeth line (use ABW)",
    "FDX": "Farringdon Elizabeth line (use ZFD)",
    "LSX": "Liverpool Street Elizabeth line (use LST)",
    "PDX": "Paddington Elizabeth line (use PAD)",
    "WHX": "Whitechapel Elizabeth line (use ZLW)",
    "HII": "Highbury & Islington duplicate (use HHY)",
    # Heritage railways, not in Darwin.
    "ZZT": "Alston (South Tynedale Railway)",
    "FRR": "Frosterley (Weardale Railway)",
    "WLH": "Wolsingham (Weardale Railway)",
    "MFD": "Minffordd Ffestiniog (Ffestiniog Railway)",
    "ZBU": "Southease - Piddinghoe Road",
}
# BIN (Bingham), CON (Connel Ferry) and PRN (Parton) are kept even though RDM answers 404 for
# them (reserved names on its web server): the Dotboard proxy builds their boards from
# neighbouring stations (proxy/src/reserved.ts). Direct-mode builds show them as unavailable.

NAME_SUFFIX = re.compile(r"\s+\(?(?:Rail(?:way)? Station|Station)\)?$", re.IGNORECASE)


# --- OSGB36 grid -> WGS84 lat/lon --------------------------------------------

def _osgb_to_osgb36_latlon(e: float, n: float) -> tuple[float, float]:
    a, b = 6377563.396, 6356256.909  # Airy 1830
    f0, lat0, lon0 = 0.9996012717, math.radians(49), math.radians(-2)
    n0, e0 = -100000, 400000
    e2 = 1 - (b * b) / (a * a)
    nn = (a - b) / (a + b)
    lat, m = lat0, 0.0
    while True:
        lat = (n - n0 - m) / (a * f0) + lat
        dl, sl = lat - lat0, lat + lat0
        m = b * f0 * (
            (1 + nn + 1.25 * nn**2 + 1.25 * nn**3) * dl
            - (3 * nn + 3 * nn**2 + 21 / 8 * nn**3) * math.sin(dl) * math.cos(sl)
            + (15 / 8 * nn**2 + 15 / 8 * nn**3) * math.sin(2 * dl) * math.cos(2 * sl)
            - 35 / 24 * nn**3 * math.sin(3 * dl) * math.cos(3 * sl)
        )
        if abs(n - n0 - m) < 1e-5:
            break
    s, c, t = math.sin(lat), math.cos(lat), math.tan(lat)
    nu = a * f0 / math.sqrt(1 - e2 * s * s)
    rho = a * f0 * (1 - e2) / (1 - e2 * s * s) ** 1.5
    eta2 = nu / rho - 1
    vii = t / (2 * rho * nu)
    viii = t / (24 * rho * nu**3) * (5 + 3 * t * t + eta2 - 9 * t * t * eta2)
    ix = t / (720 * rho * nu**5) * (61 + 90 * t * t + 45 * t**4)
    x = 1 / (c * nu)
    xi = 1 / (c * 6 * nu**3) * (nu / rho + 2 * t * t)
    xii = 1 / (c * 120 * nu**5) * (5 + 28 * t * t + 24 * t**4)
    xiia = 1 / (c * 5040 * nu**7) * (61 + 662 * t * t + 1320 * t**4 + 720 * t**6)
    de = e - e0
    lat = lat - vii * de**2 + viii * de**4 - ix * de**6
    lon = lon0 + x * de - xi * de**3 + xii * de**5 - xiia * de**7
    return lat, lon


def _helmert_osgb36_to_wgs84(lat: float, lon: float) -> tuple[float, float]:
    # OSGB36 (Airy) -> cartesian
    a, b = 6377563.396, 6356256.909
    e2 = 1 - (b * b) / (a * a)
    nu = a / math.sqrt(1 - e2 * math.sin(lat) ** 2)
    x = nu * math.cos(lat) * math.cos(lon)
    y = nu * math.cos(lat) * math.sin(lon)
    z = (1 - e2) * nu * math.sin(lat)
    # Helmert parameters OSGB36 -> WGS84
    tx, ty, tz = 446.448, -125.157, 542.060
    s = -20.4894e-6
    rx, ry, rz = (math.radians(v / 3600) for v in (0.1502, 0.2470, 0.8421))
    x2 = tx + (1 + s) * x - rz * y + ry * z
    y2 = ty + rz * x + (1 + s) * y - rx * z
    z2 = tz - ry * x + rx * y + (1 + s) * z
    # cartesian -> WGS84 lat/lon
    a, b = 6378137.000, 6356752.3142
    e2 = 1 - (b * b) / (a * a)
    p = math.hypot(x2, y2)
    lat = math.atan2(z2, p * (1 - e2))
    for _ in range(10):
        nu = a / math.sqrt(1 - e2 * math.sin(lat) ** 2)
        lat = math.atan2(z2 + e2 * nu * math.sin(lat), p)
    return math.degrees(lat), math.degrees(math.atan2(y2, x2))


def osgb_to_wgs84(easting: float, northing: float) -> tuple[float, float]:
    return _helmert_osgb36_to_wgs84(*_osgb_to_osgb36_latlon(easting, northing))


# --- NaPTAN parsing ----------------------------------------------------------

def clean_name(common_name: str) -> str:
    return NAME_SUFFIX.sub("", common_name.strip())


def _text(el: ET.Element, path: str) -> str | None:
    found = el.find(path, NS)
    return found.text.strip() if found is not None and found.text else None


def parse(xml_bytes: bytes) -> list[tuple[str, str, float, float]]:
    root = ET.fromstring(xml_bytes)
    by_crs: dict[str, tuple[str, str, float, float]] = {}
    skipped = {"inactive": 0, "not RLY": 0, "no CRS": 0, "no location": 0, "excluded": 0}
    for sp in root.iterfind("n:StopPoints/n:StopPoint", NS):
        if sp.get("Status", "active") != "active":
            skipped["inactive"] += 1
            continue
        if _text(sp, "n:StopClassification/n:StopType") != "RLY":
            skipped["not RLY"] += 1
            continue
        crs = _text(sp, "n:StopClassification/n:OffStreet/n:Rail/n:AnnotatedRailRef/n:CrsRef")
        if not crs:
            skipped["no CRS"] += 1
            continue
        loc = sp.find("n:Place/n:Location", NS)
        lat = lon = None
        if loc is not None:
            la = _text(loc, ".//n:Latitude")
            lo = _text(loc, ".//n:Longitude")
            if la and lo:
                lat, lon = float(la), float(lo)
            else:
                e, n = _text(loc, ".//n:Easting"), _text(loc, ".//n:Northing")
                if e and n:
                    lat, lon = osgb_to_wgs84(float(e), float(n))
        if lat is None:
            skipped["no location"] += 1
            continue
        name = clean_name(_text(sp, "n:Descriptor/n:CommonName") or crs)
        crs = crs.upper()
        if crs in EXCLUDE:
            skipped["excluded"] += 1
            continue
        if crs not in by_crs:  # first active record wins
            by_crs[crs] = (crs, name, round(lat, 6), round(lon, 6))
    print(f"Skipped: {skipped}", file=sys.stderr)
    return sorted(by_crs.values(), key=lambda r: r[1].lower())


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--input", type=Path, help="saved NaPTAN 910 XML instead of downloading")
    ap.add_argument("--output", type=Path, default=OUT)
    args = ap.parse_args()

    if args.input:
        data = args.input.read_bytes()
    else:
        print(f"Downloading {URL}", file=sys.stderr)
        req = urllib.request.Request(URL, headers={"User-Agent": "dotboard/0.1"})
        with urllib.request.urlopen(req, timeout=300) as resp:
            data = resp.read()

    rows = parse(data)
    if len(rows) < 2000:
        sys.exit(f"Only {len(rows)} stations parsed; source looks wrong, not writing.")

    args.output.parent.mkdir(parents=True, exist_ok=True)
    buf = io.StringIO()
    w = csv.writer(buf, lineterminator="\n")
    w.writerow(["crs", "name", "lat", "lon"])
    w.writerows(rows)
    args.output.write_text(buf.getvalue(), encoding="utf-8", newline="")
    print(f"Wrote {len(rows)} stations to {args.output}", file=sys.stderr)


if __name__ == "__main__":
    main()
