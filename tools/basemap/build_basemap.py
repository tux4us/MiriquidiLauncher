#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""
Erzeugt app/src/main/res/raw/basemap.bin, die eingebaute Grundkarte der Niederschlagskarte.

Quelle: Natural Earth (gemeinfrei, https://www.naturalearthdata.com/about/terms-of-use/), GeoJSON aus
https://github.com/nvkelso/natural-earth-vector (Ordner geojson/). Benötigte Dateien im Eingabeordner:
  ne_10m_land.geojson, ne_10m_lakes.geojson, ne_10m_admin_0_boundary_lines_land.geojson,
  ne_10m_rivers_lake_centerlines.geojson, ne_10m_rivers_europe.geojson, ne_10m_populated_places_simple.geojson

Aufruf: python3 build_basemap.py <Eingabeordner> <Ausgabedatei>
Nur Standardbibliothek; das Ergebnis ist bei gleichen Eingaben byteweise gleich.

Format (Ganzzahlen als vorzeichenlose LEB128-Varints, Koordinaten in 1/10 000 Grad, Zickzack-kodiert):
  "MLBM", Version (1 Byte = 1), Anzahl Ebenen (1 Byte)
  je Ebene: Art (1 Byte: 0 Land, 1 See, 2 Grenze, 3 Fluss), Anzahl Linien
    je Linie: Anzahl Punkte, erster Punkt (Breite, Länge absolut), weitere Punkte als Differenz zum Vorgänger
  Anzahl Orte, je Ort: Rang (1 Byte, Natural-Earth-scalerank 0 = wichtig), Breite, Länge, Namenslänge, Name (UTF-8)
Land und See sind geschlossene Ringe (Flächen), Grenze und Fluss offene Linien.
"""
import json
import os
import sys

SCALE = 10_000          # 1/10 000 Grad ≈ 11 m
TOLERANCE = 0.01        # Douglas-Peucker in Grad (≈ 1 km), bei Zoom 8 etwa 2 dp Abweichung
MIN_EXTENT = 0.05       # kleinere Flächen und Linien entfallen (Inseln, Teiche)
MAX_PLACE_RANK = 10     # Natural-Earth-scalerank (0 bis 10); größere Werte = unbedeutendere Orte


def rdp(points, eps):
    """Douglas-Peucker ohne Rekursion."""
    if len(points) < 3:
        return points
    keep = [False] * len(points)
    keep[0] = keep[-1] = True
    stack = [(0, len(points) - 1)]
    while stack:
        a, b = stack.pop()
        ax, ay = points[a]
        bx, by = points[b]
        dx, dy = bx - ax, by - ay
        norm = (dx * dx + dy * dy) ** 0.5
        best, index = 0.0, -1
        for i in range(a + 1, b):
            px, py = points[i]
            if norm == 0:
                d = ((px - ax) ** 2 + (py - ay) ** 2) ** 0.5
            else:
                d = abs(dy * px - dx * py + bx * ay - by * ax) / norm
            if d > best:
                best, index = d, i
        if best > eps and index > 0:
            keep[index] = True
            stack.append((a, index))
            stack.append((index, b))
    return [p for p, k in zip(points, keep) if k]


def rings(path):
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    out = []
    for feature in data["features"]:
        g = feature.get("geometry")
        if not g:
            continue
        t, c = g["type"], g["coordinates"]
        if t == "LineString":
            out.append(c)
        elif t in ("MultiLineString", "Polygon"):
            out.extend(c)
        elif t == "MultiPolygon":
            for polygon in c:
                out.extend(polygon)
    return out


def extent(line):
    xs = [p[0] for p in line]
    ys = [p[1] for p in line]
    return max(max(xs) - min(xs), max(ys) - min(ys))


def varint(n, out):
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return


def zigzag(n):
    return (n << 1) ^ (n >> 63)


def encode_line(line, out):
    pts = [(round(lat * SCALE), round(lon * SCALE)) for lon, lat in (p[:2] for p in line)]
    dedup = [pts[0]] + [p for i, p in enumerate(pts[1:], 1) if p != pts[i - 1]]
    varint(len(dedup), out)
    prev = (0, 0)
    for lat, lon in dedup:
        varint(zigzag(lat - prev[0]), out)
        varint(zigzag(lon - prev[1]), out)
        prev = (lat, lon)


def main(src, dst):
    # Flüsse: Weltebene plus europäische Ergänzung (kleinere Flüsse wie Váh, Hron) in einer Ebene.
    layers = [
        (0, ["ne_10m_land.geojson"], True),
        (1, ["ne_10m_lakes.geojson"], True),
        (2, ["ne_10m_admin_0_boundary_lines_land.geojson"], False),
        (3, ["ne_10m_rivers_lake_centerlines.geojson", "ne_10m_rivers_europe.geojson"], False),
    ]
    out = bytearray(b"MLBM")
    out.append(1)
    out.append(len(layers))
    stats = []
    for kind, names, closed in layers:
        lines = []
        source = [line for name in names for line in rings(os.path.join(src, name))]
        for line in source:
            if len(line) < 2 or extent(line) < MIN_EXTENT:
                continue
            simple = rdp([tuple(p[:2]) for p in line], TOLERANCE)
            if len(simple) >= (4 if closed else 2):
                lines.append(simple)
        out.append(kind)
        varint(len(lines), out)
        for line in lines:
            encode_line(line, out)
        stats.append((" + ".join(names), len(lines), sum(len(l) for l in lines)))

    with open(os.path.join(src, "ne_10m_populated_places_simple.geojson"), encoding="utf-8") as f:
        places = json.load(f)["features"]
    chosen = []
    for feature in places:
        p = feature["properties"]
        rank = int(p.get("scalerank") or 10)
        name = (p.get("name") or "").strip()
        if rank > MAX_PLACE_RANK or not name:
            continue
        lon, lat = feature["geometry"]["coordinates"][:2]
        chosen.append((rank, -(p.get("pop_max") or 0), name, lat, lon))
    chosen.sort()
    varint(len(chosen), out)
    for rank, _, name, lat, lon in chosen:
        out.append(rank)
        varint(zigzag(round(lat * SCALE)), out)
        varint(zigzag(round(lon * SCALE)), out)
        raw = name.encode("utf-8")[:120]
        varint(len(raw), out)
        out.extend(raw)
    stats.append(("places", len(chosen), 0))

    with open(dst, "wb") as f:
        f.write(out)
    for s in stats:
        print("%-48s %6d Linien %8d Punkte" % s)
    print("Größe:", len(out), "Bytes")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
