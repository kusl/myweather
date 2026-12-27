import argparse
import csv
import hashlib
import io
import json
import logging
import math
import os
import re
import struct
import sys
import time
import urllib.error
import urllib.request
import zipfile
import zlib
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from dataclasses import asdict, dataclass
from pathlib import Path

import numpy as np
import pyogrio
import shapely

ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "app/src/main/assets/basemap.mwmap"
MANIFEST = ROOT / "scripts/mapdata/manifest.json"
CENSUS = "https://www2.census.gov"
USER_AGENT = "MyWeather-map-builder (+https://github.com/kusl/myweather)"

MAGIC = b"MWMAP1"
TILES_PER_DEGREE = 4
UNITS_PER_DEGREE = 20_000
COLUMNS = 360 * TILES_PER_DEGREE
MARGIN = 0.002
METERS_PER_DEGREE = 111_194.93

MIN_WATER_FEATURE = 10_000
MIN_ISLAND_AREA = 15_000
MIN_ROAD_LENGTH = 40
NOT_OPEN_WATER = {"H2025", "H2081"}
WATER_BATCH = 100_000
LABEL_SPACING = 0.05
BUDGET_MIB = 15.0

PLACE, INTERSTATE, US_ROUTE, STATE_ROUTE = range(4)
ROUTE_KINDS = {"I": INTERSTATE, "U": US_ROUTE, "S": STATE_ROUTE}
ROUTE_NUMBER = re.compile(r"\b(\d+[A-Za-z]?)\b(?: (Bus|Byp|Alt|Spur|Loop|Trk))?\b")

STATES = {
    "01": "AL", "02": "AK", "04": "AZ", "05": "AR", "06": "CA", "08": "CO", "09": "CT", "10": "DE",
    "11": "DC", "12": "FL", "13": "GA", "15": "HI", "16": "ID", "17": "IL", "18": "IN", "19": "IA",
    "20": "KS", "21": "KY", "22": "LA", "23": "ME", "24": "MD", "25": "MA", "26": "MI", "27": "MN",
    "28": "MS", "29": "MO", "30": "MT", "31": "NE", "32": "NV", "33": "NH", "34": "NJ", "35": "NM",
    "36": "NY", "37": "NC", "38": "ND", "39": "OH", "40": "OK", "41": "OR", "42": "PA", "44": "RI",
    "45": "SC", "46": "SD", "47": "TN", "48": "TX", "49": "UT", "50": "VT", "51": "VA", "53": "WA",
    "54": "WV", "55": "WI", "56": "WY", "60": "AS", "66": "GU", "69": "MP", "72": "PR", "78": "VI",
}

LANDMARKS = {
    "Norfolk VA": (36.8508, -76.2859),
    "New York NY": (40.7128, -74.0060),
    "Chicago IL": (41.8781, -87.6298),
    "Denver CO": (39.7392, -104.9903),
    "Seattle WA": (47.6062, -122.3321),
    "Miami FL": (25.7617, -80.1918),
    "Anchorage AK": (61.2181, -149.9003),
    "Honolulu HI": (21.3069, -157.8583),
    "San Juan PR": (18.4655, -66.1057),
    "Hagatna GU": (13.4757, 144.7489),
}

log = logging.getLogger("mapdata")


class MapDataError(RuntimeError):
    pass


@dataclass(frozen=True)
class Detail:
    road_meters: int
    water_meters: int
    smallest_water: int


DETAILS = (
    Detail(15, 20, 60_000),
    Detail(18, 30, 100_000),
    Detail(25, 40, 150_000),
    Detail(35, 50, 250_000),
    Detail(50, 70, 500_000),
)


@dataclass(frozen=True)
class Source:
    kind: str
    name: str
    url: str
    bytes: int
    modified: str


class Census:
    def __init__(self, base=CENSUS, attempts=5, pause=2.0):
        self.base = base.rstrip("/")
        self.attempts = attempts
        self.pause = pause

    def _open(self, url, method="GET"):
        request = urllib.request.Request(url, method=method, headers={"User-Agent": USER_AGENT})
        for attempt in range(1, self.attempts + 1):
            try:
                return urllib.request.urlopen(request, timeout=120)
            except urllib.error.HTTPError as failure:
                if failure.code == 404 or attempt == self.attempts:
                    raise
                reason = f"HTTP {failure.code}"
            except OSError as failure:
                if attempt == self.attempts:
                    raise
                reason = str(failure)
            wait = self.pause * 2 ** (attempt - 1)
            log.warning("%s for %s, retrying in %.0f s", reason, url, wait)
            time.sleep(wait)

    def listing(self, path):
        with self._open(f"{self.base}{path}") as response:
            return response.read().decode("utf-8", "replace")

    def describe(self, kind, path, name):
        url = f"{self.base}{path}{name}"
        with self._open(url, "HEAD") as response:
            size = int(response.headers["Content-Length"])
            return Source(kind, name, url, size, response.headers.get("Last-Modified", ""))

    def sources(self, year):
        roads_path = f"/geo/tiger/TIGER{year}/PRISECROADS/"
        water_path = f"/geo/tiger/TGRGPKG{year % 100:02d}/"
        places_path = f"/geo/docs/maps-data/data/gazetteer/{year}_Gazetteer/"
        roads = sorted(set(re.findall(rf"tl_{year}_\d\d_prisecroads\.zip", self.listing(roads_path))))
        water = sorted(set(re.findall(rf"tlgpkg_{year}_(?:a_)?us_areawater\.gpkg\.zip", self.listing(water_path))))
        if not roads or not water:
            raise MapDataError(f"The {year} release is incomplete: {len(roads)} road files, {len(water)} water files.")
        wanted = [("roads", roads_path, name) for name in roads]
        wanted.append(("water", water_path, water[0]))
        wanted.append(("places", places_path, f"{year}_Gaz_place_national.zip"))
        with ThreadPoolExecutor(4) as pool:
            return list(pool.map(lambda item: self.describe(*item), wanted))

    def latest(self):
        years = sorted({int(year) for year in re.findall(r"TIGER(20\d\d)/", self.listing("/geo/tiger/"))}, reverse=True)
        for year in years[:3]:
            try:
                return year, self.sources(year)
            except (MapDataError, urllib.error.HTTPError) as failure:
                log.info("Skipping %s: %s", year, failure)
        raise MapDataError("No complete release was found.")

    def download(self, source, folder):
        target = folder / source.name
        digest_file = target.with_name(f"{target.name}.sha256")
        if target.exists() and target.stat().st_size == source.bytes and digest_file.exists():
            return target, digest_file.read_text()
        partial = target.with_name(f"{target.name}.part")
        for attempt in range(1, self.attempts + 1):
            digest = hashlib.sha256()
            try:
                with self._open(source.url) as response, partial.open("wb") as output:
                    while chunk := response.read(1 << 20):
                        output.write(chunk)
                        digest.update(chunk)
                size = partial.stat().st_size
                if size != source.bytes:
                    raise OSError(f"got {size} of {source.bytes} bytes")
                partial.replace(target)
                digest_file.write_text(digest.hexdigest())
                log.info("Downloaded %s (%.1f MiB)", source.name, size / 2**20)
                return target, digest.hexdigest()
            except OSError as failure:
                if attempt == self.attempts:
                    raise
                log.warning("%s: %s, trying again", source.name, failure)
                time.sleep(self.pause * 2 ** (attempt - 1))


def tile_of(latitude, longitude):
    row = math.floor((latitude + 90) * TILES_PER_DEGREE)
    column = math.floor((longitude + 180) * TILES_PER_DEGREE) % COLUMNS
    return row * COLUMNS + column


def tile_origin(key):
    return key // COLUMNS / TILES_PER_DEGREE - 90, key % COLUMNS / TILES_PER_DEGREE - 180


def scatter(geometries, tiles):
    bounds = shapely.bounds(geometries)
    usable = ~np.isnan(bounds).any(axis=1)
    low = np.floor((bounds[:, :2] - MARGIN + (180, 90)) * TILES_PER_DEGREE)
    high = np.floor((bounds[:, 2:] + MARGIN + (180, 90)) * TILES_PER_DEGREE)
    for index in np.flatnonzero(usable):
        geometry = geometries[index]
        west, south = low[index].astype(int)
        east, north = high[index].astype(int)
        if west == east and south == north:
            tiles[int(south * COLUMNS + west % COLUMNS)].append(geometry)
            continue
        shapely.prepare(geometry)
        for row in range(south, north + 1):
            for column in range(west, east + 1):
                box = shapely.box(
                    column / TILES_PER_DEGREE - 180 - MARGIN,
                    row / TILES_PER_DEGREE - 90 - MARGIN,
                    (column + 1) / TILES_PER_DEGREE - 180 + MARGIN,
                    (row + 1) / TILES_PER_DEGREE - 90 + MARGIN,
                )
                if not shapely.intersects(geometry, box):
                    continue
                piece = shapely.intersection(geometry, box)
                if not shapely.is_empty(piece):
                    tiles[int(row * COLUMNS + column % COLUMNS)].append(piece)


def parts_of(geometry, kind):
    parts = shapely.get_parts(np.atleast_1d(geometry))
    while len(parts) and (shapely.get_type_id(parts) > 3).any():
        parts = shapely.get_parts(parts)
    return parts[shapely.get_type_id(parts) == kind]


def stretch(geometry, factor):
    return shapely.transform(geometry, lambda points: points * (factor, 1.0))


def dissolve_water(pieces, squeeze):
    polygons = parts_of(stretch(shapely.union_all(np.array(pieces, dtype=object)), squeeze), 3)
    polygons = polygons[shapely.area(polygons) * METERS_PER_DEGREE**2 >= DETAILS[0].smallest_water]
    kept = []
    for polygon in polygons:
        holes = shapely.get_rings(polygon)[1:]
        islands = [hole for hole in holes if shapely.area(shapely.polygons(hole)) * METERS_PER_DEGREE**2 >= MIN_ISLAND_AREA]
        kept.append(shapely.polygons(shapely.get_exterior_ring(polygon), islands or None))
    return np.array(kept, dtype=object)


def dissolve_roads(pieces, squeeze):
    merged = shapely.line_merge(stretch(shapely.union_all(np.array(pieces, dtype=object)), squeeze))
    lines = parts_of(merged, 1)
    return lines[shapely.length(lines) * METERS_PER_DEGREE >= MIN_ROAD_LENGTH]


def route_label(name, kind, postal):
    match = ROUTE_NUMBER.search(name or "")
    if match is None:
        return None
    number = " ".join(part for part in (match[1].upper(), match[2]) if part)
    return {INTERSTATE: f"I-{number}", US_ROUTE: f"US {number}", STATE_ROUTE: f"{postal} {number}"}[kind]


def route_labels(geometries, names, types, postal, labels):
    for code, kind in ROUTE_KINDS.items():
        texts = np.array([route_label(n, kind, postal) if t == code else None for n, t in zip(names, types)], dtype=object)
        chosen = np.flatnonzero([text is not None for text in texts])
        if not len(chosen):
            continue
        dense = shapely.segmentize(geometries[chosen], LABEL_SPACING / 4)
        points, owner = shapely.get_coordinates(dense, return_index=True)
        spellings, spelling = np.unique(texts[chosen].astype(str), return_inverse=True)
        cells = np.floor(points / LABEL_SPACING).astype(np.int64)
        away = np.hypot(*(points - (cells + 0.5) * LABEL_SPACING).T)
        order = np.lexsort((points[:, 1], points[:, 0], away, spelling[owner], cells[:, 1], cells[:, 0]))
        identity = np.column_stack((cells[order], spelling[owner][order]))
        first = np.ones(len(order), dtype=bool)
        first[1:] = (identity[1:] != identity[:-1]).any(axis=1)
        for index in order[first]:
            longitude, latitude = points[index]
            text = str(spellings[spelling[owner[index]]])
            labels[tile_of(latitude, longitude)].append((kind, 0, longitude, latitude, text))


def place_name(name):
    words = name.split()
    while len(words) > 1 and (words[-1].islower() or words[-1] == "CDP"):
        words.pop()
    return " ".join(words)


def place_labels(path, labels):
    with zipfile.ZipFile(path) as archive:
        text = archive.read(archive.namelist()[0]).decode("utf-8-sig")
    header = text.split("\n", 1)[0]
    rows = csv.DictReader(io.StringIO(text), delimiter="|" if "|" in header else "\t", quoting=csv.QUOTE_NONE)
    count = 0
    for row in rows:
        row = {key.strip(): (value or "").strip() for key, value in row.items() if key}
        latitude, longitude = float(row["INTPTLAT"]), float(row["INTPTLONG"])
        weight = min(round(float(row["ALAND"]) / 1e6 * 10), 99_999)
        labels[tile_of(latitude, longitude)].append((PLACE, weight, longitude, latitude, place_name(row["NAME"])))
        count += 1
    if not count:
        raise MapDataError(f"{path.name} has no places in it.")
    return count


def read_features(path, **options):
    try:
        meta, _, geometry, columns = pyogrio.raw.read(path, **options)
    except UnicodeDecodeError:
        log.warning("%s isn't UTF-8, reading it as Latin-1", Path(path).name)
        meta, _, geometry, columns = pyogrio.raw.read(path, encoding="ISO-8859-1", **options)
    return shapely.force_2d(shapely.from_wkb(geometry)), dict(zip(meta["fields"], columns))


def load_roads(files, labels):
    primary, secondary = defaultdict(list), defaultdict(list)
    for path in files:
        geometries, fields = read_features(path)
        fips = re.search(r"tl_\d{4}_(\d\d)_", path.name)[1]
        route_labels(geometries, fields["FULLNAME"], fields["RTTYP"], STATES.get(fips, "SR"), labels)
        for code, tiles in (("S1100", primary), ("S1200", secondary)):
            scatter(geometries[fields["MTFCC"] == code], tiles)
        log.info("Read %s: %d roads", path.name, len(geometries))
    return primary, secondary


def load_water(path, work):
    tiles = defaultdict(list)
    with zipfile.ZipFile(path) as archive:
        name = next(entry for entry in archive.namelist() if entry.endswith(".gpkg"))
        database = Path(archive.extract(name, work))
    try:
        layer = next(
            str(entry[0])
            for entry in pyogrio.list_layers(database)
            if entry[1] is not None and "AWATER" in pyogrio.read_info(database, layer=str(entry[0]))["fields"]
        )
        fid = pyogrio.read_info(database, layer=layer)["fid_column"] or "fid"
        ids = pyogrio.raw.read(database, layer=layer, columns=[], read_geometry=False, return_fids=True)[1]
        kept = 0
        for start in range(int(ids.min()), int(ids.max()) + 1, WATER_BATCH):
            window = f'"{fid}" >= {start} AND "{fid}" < {start + WATER_BATCH} AND AWATER >= {MIN_WATER_FEATURE}'
            geometries, fields = read_features(database, layer=layer, columns=["MTFCC"], where=window)
            if not len(geometries):
                continue
            open_water = geometries[~np.isin(fields["MTFCC"].astype(str), list(NOT_OPEN_WATER))]
            broken = ~shapely.is_valid(open_water)
            open_water[broken] = shapely.make_valid(open_water[broken])
            kept += len(open_water)
            scatter(open_water, tiles)
        log.info("Read %s: %d of %d water areas", path.name, kept, len(ids))
        return tiles
    finally:
        database.unlink()


def varints(numbers):
    values = np.asarray(numbers, dtype=np.uint64)
    steps = np.arange(5, dtype=np.uint64) * np.uint64(7)
    groups = (values[:, None] >> steps) & np.uint64(0x7F)
    lengths = 1 + (values[:, None] >> steps[1:] > 0).sum(axis=1)
    position = np.arange(5)
    groups |= np.where(position < lengths[:, None] - 1, np.uint64(0x80), np.uint64(0))
    return groups[position < lengths[:, None]].astype(np.uint8).tobytes()


class TileWriter:
    def __init__(self, key):
        self.south, self.west = tile_origin(key)
        self.numbers = []
        self.cursor = np.zeros(2, dtype=np.int64)

    def quantize(self, points):
        return np.rint((points - (self.west, self.south)) * UNITS_PER_DEGREE).astype(np.int64)

    def move(self, points):
        steps = np.diff(points, axis=0, prepend=self.cursor[None])
        self.cursor = points[-1]
        self.numbers.append(((steps << 1) ^ (steps >> 63)).ravel())

    def shapes(self, outlines, least, closed):
        kept = []
        for outline in outlines:
            points = self.quantize(outline)
            points = points[np.insert((np.diff(points, axis=0) != 0).any(axis=1), 0, True)]
            if closed and len(points) > 1 and (points[0] == points[-1]).all():
                points = points[:-1]
            if len(points) >= least:
                kept.append(points)
        self.numbers.append([len(kept)])
        for points in kept:
            self.numbers.append([len(points)])
            self.move(points)
        return len(kept)

    def labels(self, labels):
        self.numbers.append([len(labels)])
        for kind, weight, longitude, latitude, text in labels:
            self.numbers.append([kind, weight])
            self.move(self.quantize(np.array([[longitude, latitude]])))
            self.numbers.append([len(text), *map(ord, text)])

    def finish(self):
        return zlib.compress(varints(np.concatenate(self.numbers)), 9)


def outlines_of(geometries, tolerance, squeeze, rings):
    if not len(geometries):
        return []
    simple = shapely.simplify(geometries, tolerance / METERS_PER_DEGREE, preserve_topology=True)
    pieces = shapely.get_rings(simple) if rings else simple
    points, owner = shapely.get_coordinates(pieces, return_index=True)
    points /= (squeeze, 1.0)
    return np.split(points, np.flatnonzero(np.diff(owner)) + 1) if len(points) else []


def write_pack(shapes, labels, detail, title):
    index, blobs = [], []
    totals = Counter()
    previous = 0
    for key in sorted(shapes.keys() | labels.keys()):
        water, primary, secondary, squeeze = shapes.get(key, ((), (), (), 1.0))
        if len(water):
            water = water[shapely.area(water) * METERS_PER_DEGREE**2 >= detail.smallest_water]
        writer = TileWriter(key)
        totals["water"] += writer.shapes(outlines_of(water, detail.water_meters, squeeze, True), 3, True)
        totals["primary_roads"] += writer.shapes(outlines_of(primary, detail.road_meters, squeeze, False), 2, False)
        totals["secondary_roads"] += writer.shapes(outlines_of(secondary, detail.road_meters, squeeze, False), 2, False)
        chosen = sorted(labels.get(key, ()), key=lambda label: (label[0], -label[1], label[4], label[2], label[3]))
        writer.labels(chosen)
        totals["labels"] += len(chosen)
        blob = writer.finish()
        index += [key - previous, len(blob)]
        previous = key
        blobs.append(blob)
    totals["tiles"] = len(blobs)
    header = [TILES_PER_DEGREE, UNITS_PER_DEGREE, len(title), *map(ord, title), len(blobs), *index]
    packed_index = zlib.compress(varints(header), 9)
    return b"".join((MAGIC, struct.pack(">I", len(packed_index)), packed_index, *blobs)), dict(totals)


class PackReader:
    def __init__(self, data):
        if data[: len(MAGIC)] != MAGIC:
            raise MapDataError("That isn't a map pack.")
        size = struct.unpack(">I", data[len(MAGIC) : len(MAGIC) + 4])[0]
        start = len(MAGIC) + 4
        numbers = self._numbers(data[start : start + size])
        self.tiles_per_degree, self.units_per_degree = next(numbers), next(numbers)
        self.title = self._text(numbers)
        self.tiles = {}
        key, offset = 0, start + size
        for _ in range(next(numbers)):
            key += next(numbers)
            length = next(numbers)
            self.tiles[key] = data[offset : offset + length]
            offset += length
        if offset != len(data):
            raise MapDataError(f"The pack should be {offset} bytes but is {len(data)}.")

    @staticmethod
    def _numbers(blob):
        value = shift = 0
        for byte in zlib.decompress(blob):
            value |= (byte & 0x7F) << shift
            shift += 7
            if byte < 0x80:
                yield value
                value = shift = 0

    @staticmethod
    def _text(numbers):
        return "".join(chr(next(numbers)) for _ in range(next(numbers)))

    def tile(self, key):
        numbers = self._numbers(self.tiles[key])
        south, west = tile_origin(key)
        cursor = [0, 0]

        def point():
            for axis in (0, 1):
                value = next(numbers)
                cursor[axis] += (value >> 1) ^ -(value & 1)
            return west + cursor[0] / self.units_per_degree, south + cursor[1] / self.units_per_degree

        def shapes():
            return [[point() for _ in range(next(numbers))] for _ in range(next(numbers))]

        content = {"water": shapes(), "primary": shapes(), "secondary": shapes(), "labels": []}
        for _ in range(next(numbers)):
            kind, weight = next(numbers), next(numbers)
            position = point()
            content["labels"].append((kind, weight, *position, self._text(numbers)))
        if next(numbers, None) is not None:
            raise MapDataError(f"Tile {key} has data left over.")
        return content


def verify(data, landmarks):
    reader = PackReader(data)
    for key in reader.tiles:
        reader.tile(key)
    for name, (latitude, longitude) in landmarks.items():
        key = tile_of(latitude, longitude)
        if key not in reader.tiles:
            raise MapDataError(f"There is no map around {name}.")
        content = reader.tile(key)
        if not content["primary"] and not content["secondary"]:
            raise MapDataError(f"There are no roads around {name}.")
        if not content["water"]:
            log.warning("There is no water around %s", name)
    log.info("Checked %d tiles and %d landmarks", len(reader.tiles), len(landmarks))


def build(census, year, sources, work, pack, manifest, budget_mib, landmarks):
    work.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(4) as pool:
        fetched = list(pool.map(lambda source: census.download(source, work), sources))
    files = defaultdict(list)
    for source, (path, _) in zip(sources, fetched):
        files[source.kind].append(path)

    labels = defaultdict(list)
    log.info("Read %d places", place_labels(files["places"][0], labels))
    primary, secondary = load_roads(files["roads"], labels)
    water = load_water(files["water"][0], work)

    shapes = {}
    for key in sorted(primary.keys() | secondary.keys() | water.keys()):
        squeeze = math.cos(math.radians(tile_origin(key)[0] + 0.5 / TILES_PER_DEGREE))
        shapes[key] = (
            dissolve_water(water.pop(key), squeeze) if key in water else (),
            dissolve_roads(primary.pop(key), squeeze) if key in primary else (),
            dissolve_roads(secondary.pop(key), squeeze) if key in secondary else (),
            squeeze,
        )
    log.info("Dissolved %d tiles", len(shapes))

    title = f"U.S. Census Bureau, TIGER/Line {year}"
    for detail in DETAILS:
        data, totals = write_pack(shapes, labels, detail, title)
        size = len(data) / 2**20
        log.info("With %s the pack is %.2f MiB: %s", detail, size, totals)
        if size <= budget_mib:
            break
    else:
        raise MapDataError(f"The pack is {size:.1f} MiB at the lowest detail, over the {budget_mib:g} MiB budget.")

    verify(data, landmarks)
    pack.parent.mkdir(parents=True, exist_ok=True)
    pack.write_bytes(data)
    document = {
        "vintage": year,
        "title": title,
        "pack": {
            "bytes": len(data),
            "sha256": hashlib.sha256(data).hexdigest(),
            **asdict(detail),
            **totals,
        },
        "sources": [{**asdict(source), "sha256": digest} for source, (_, digest) in zip(sources, fetched)],
    }
    manifest.write_text(json.dumps(document, indent=2) + "\n")
    return document


def is_current(manifest, pack, sources):
    if not manifest.exists() or not pack.exists():
        return False
    known = json.loads(manifest.read_text())["sources"]
    return [{key: value for key, value in entry.items() if key != "sha256"} for entry in known] == [
        asdict(source) for source in sources
    ]


def report(**values):
    for key, value in values.items():
        print(f"{key}={value}")
    if output := os.environ.get("GITHUB_OUTPUT"):
        with open(output, "a", encoding="utf-8") as stream:
            stream.writelines(f"{key}={value}\n" for key, value in values.items())


def main(arguments=None):
    parser = argparse.ArgumentParser(description="Builds the offline map that ships inside MyWeather.")
    parser.add_argument("command", choices=("check", "build", "verify"))
    parser.add_argument("--year", type=int)
    parser.add_argument("--census", default=CENSUS)
    parser.add_argument("--work", type=Path, default=ROOT / "build/mapdata")
    parser.add_argument("--pack", type=Path, default=PACK)
    parser.add_argument("--manifest", type=Path, default=MANIFEST)
    parser.add_argument("--budget-mib", type=float, default=BUDGET_MIB)
    options = parser.parse_args(arguments)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    try:
        if options.command == "verify":
            verify(options.pack.read_bytes(), LANDMARKS)
            return 0
        census = Census(options.census)
        year, sources = (options.year, census.sources(options.year)) if options.year else census.latest()
        if options.command == "check":
            report(vintage=year, changed=str(not is_current(options.manifest, options.pack, sources)).lower())
            return 0
        document = build(
            census, year, sources, options.work, options.pack, options.manifest, options.budget_mib, LANDMARKS,
        )
        report(vintage=year, size=f"{document['pack']['bytes'] / 2**20:.2f} MiB")
        return 0
    except (MapDataError, OSError) as failure:
        log.error("%s", failure)
        return 1


if __name__ == "__main__":
    sys.exit(main())
