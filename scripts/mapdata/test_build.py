import functools
import http.server
import json
import math
import tempfile
import threading
import unittest
import urllib.error
import zipfile
from pathlib import Path

import numpy as np
import pyogrio
import shapely

import build

YEAR = 2031
NORFOLK = (36.85, -76.28)
PLACES = """USPS|GEOID|GEOIDFQ|ANSICODE|NAME|LSAD|FUNCSTAT|ALAND|AWATER|ALAND_SQMI|AWATER_SQMI|INTPTLAT|INTPTLONG
VA|5157000|1600000US5157000|01498557|Norfolk city|25|F|137970000|110000000|53.270|42.5|36.850000|-76.280000
VA|5100001|1600000US5100001|01498558|Pine Ridge CDP|57|S|2500000|0|0.965|0.|36.900000|-76.300000
"""


def write_layer(path, driver, layer, geometries, geometry_type, fields):
    pyogrio.raw.write(
        path,
        shapely.to_wkb(np.array(geometries, dtype=object)),
        [np.array(values, dtype=object if isinstance(values[0], str) else float) for values in fields.values()],
        list(fields),
        layer=layer,
        driver=driver,
        geometry_type=geometry_type,
        crs="EPSG:4269",
        encoding="UTF-8",
    )


def zip_files(target, files):
    target.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as archive:
        for file in files:
            archive.write(file, file.name)


def publish(root):
    scratch = root / "scratch"
    scratch.mkdir()
    latitude, longitude = NORFOLK
    interstate = shapely.linestrings([[longitude - 0.4, latitude], [longitude + 0.4, latitude + 0.001]])
    street = shapely.linestrings([[longitude, latitude - 0.02], [longitude, latitude + 0.02]])
    roads = scratch / f"tl_{YEAR}_51_prisecroads.shp"
    write_layer(
        roads, "ESRI Shapefile", None, [interstate, interstate, street, street], "LineString",
        {
            "LINEARID": ["1", "2", "3", "4"],
            "FULLNAME": ["I- 64", "Hampton Roads Beltway", "State Rte 168", "Ca\u00f1on Blvd"],
            "RTTYP": ["I", "M", "S", "M"],
            "MTFCC": ["S1100", "S1100", "S1200", "S1200"],
        },
    )
    zip_files(root / f"geo/tiger/TIGER{YEAR}/PRISECROADS/tl_{YEAR}_51_prisecroads.zip", scratch.glob("tl_*"))

    west, south = longitude - 0.15, latitude + 0.01
    lake = shapely.box(west, south, west + 0.02, south + 0.02)
    island = shapely.box(west + 0.004, south + 0.004, west + 0.010, south + 0.010)
    twin = shapely.box(west + 0.02, south, west + 0.03, south + 0.02)
    pond = shapely.box(longitude - 0.05, latitude, longitude - 0.0495, latitude + 0.0005)
    swamp = shapely.box(longitude - 0.1, latitude, longitude - 0.08, latitude + 0.02)
    water = scratch / f"tlgpkg_{YEAR}_us_areawater.gpkg"
    write_layer(
        water, "GPKG", "areawater", [shapely.difference(lake, island), twin, pond, swamp], "Polygon",
        {
            "HYDROID": ["1", "2", "3", "4"],
            "MTFCC": ["H2030", "H2030", "H2030", "H2025"],
            "AWATER": [3_000_000.0, 1_900_000.0, 2_400.0, 3_900_000.0],
        },
    )
    zip_files(root / f"geo/tiger/TGRGPKG{YEAR % 100}/{water.name}.zip", [water])

    places = scratch / f"{YEAR}_Gaz_place_national.txt"
    places.write_text(PLACES, encoding="utf-8")
    zip_files(
        root / f"geo/docs/maps-data/data/gazetteer/{YEAR}_Gazetteer/{YEAR}_Gaz_place_national.zip", [places],
    )
    (root / f"geo/tiger/TIGER{YEAR + 1}/PRISECROADS").mkdir(parents=True)


class QuietHandler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass


class PipelineTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.folder = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.folder.cleanup)
        root = Path(cls.folder.name)
        site = root / "site"
        site.mkdir()
        publish(site)
        server = http.server.ThreadingHTTPServer(
            ("127.0.0.1", 0), functools.partial(QuietHandler, directory=str(site)),
        )
        threading.Thread(target=server.serve_forever, daemon=True).start()
        cls.addClassCleanup(server.server_close)
        cls.addClassCleanup(server.shutdown)
        cls.census = build.Census(f"http://127.0.0.1:{server.server_port}", attempts=2, pause=0.01)
        cls.pack, cls.manifest = root / "assets/basemap.mwmap", root / "manifest.json"
        cls.year, cls.sources = cls.census.latest()
        cls.document = build.build(
            cls.census, cls.year, cls.sources, root / "work", cls.pack, cls.manifest, 1.0, {"Norfolk": NORFOLK},
        )
        cls.reader = build.PackReader(cls.pack.read_bytes())
        cls.tile = cls.reader.tile(build.tile_of(*NORFOLK))

    def test_an_unfinished_release_is_skipped(self):
        self.assertEqual(YEAR, self.year)
        self.assertEqual(["roads", "water", "places"], [source.kind for source in self.sources])

    def test_the_manifest_describes_the_pack(self):
        saved = json.loads(self.manifest.read_text())
        self.assertEqual(self.document, saved)
        self.assertEqual(self.pack.stat().st_size, saved["pack"]["bytes"])
        self.assertTrue(all(len(source["sha256"]) == 64 for source in saved["sources"]))
        self.assertTrue(build.is_current(self.manifest, self.pack, self.sources))
        self.assertFalse(build.is_current(self.manifest, self.pack, self.sources[1:]))
        self.assertEqual(f"U.S. Census Bureau, TIGER/Line {YEAR}", self.reader.title)

    def test_touching_water_becomes_one_shape_and_keeps_its_island(self):
        rings = sorted(self.tile["water"], key=lambda ring: -shapely.area(shapely.polygons(ring)))
        self.assertEqual(2, len(rings))
        self.assertAlmostEqual(0.03, max(x for x, _ in rings[0]) - min(x for x, _ in rings[0]), delta=0.0002)
        self.assertAlmostEqual(0.006, max(x for x, _ in rings[1]) - min(x for x, _ in rings[1]), delta=0.0002)

    def test_a_road_with_two_names_is_drawn_once_and_crosses_tiles(self):
        self.assertEqual(1, len(self.tile["primary"]))
        self.assertEqual(1, len(self.tile["secondary"]))
        key = build.tile_of(*NORFOLK)
        self.assertIn(key - 1, self.reader.tiles)
        self.assertIn(key + 1, self.reader.tiles)

    def test_coordinates_survive_the_round_trip(self):
        line = min(self.tile["secondary"], key=len)
        self.assertAlmostEqual(NORFOLK[1], line[0][0], delta=0.00005)
        self.assertAlmostEqual(NORFOLK[0], line[0][1], delta=0.0201)

    def test_labels_are_short_and_ranked(self):
        labels = [(kind, text) for kind, _, _, _, text in self.tile["labels"]]
        self.assertEqual([(build.PLACE, "Norfolk"), (build.PLACE, "Pine Ridge")], labels[:2])
        self.assertIn((build.INTERSTATE, "I-64"), labels)
        self.assertIn((build.STATE_ROUTE, "VA 168"), labels)

    def test_a_place_without_roads_fails_the_check(self):
        with self.assertRaises(build.MapDataError):
            build.verify(self.pack.read_bytes(), {"Denver": (39.74, -104.99)})

    def test_a_damaged_pack_is_refused(self):
        with self.assertRaises(build.MapDataError):
            build.PackReader(self.pack.read_bytes()[:-1])
        with self.assertRaises(build.MapDataError):
            build.PackReader(b"PK\x03\x04 not a map")

    def test_a_pack_over_budget_fails(self):
        with tempfile.TemporaryDirectory() as folder, self.assertRaises(build.MapDataError):
            root = Path(folder)
            build.build(
                self.census, YEAR, self.sources, root, root / "pack", root / "manifest.json", 0.000001,
                {"Norfolk": NORFOLK},
            )

    def test_a_missing_file_is_not_retried_forever(self):
        with self.assertRaises(urllib.error.HTTPError):
            self.census.listing("/nowhere/")


class NamingTest(unittest.TestCase):
    def test_route_numbers(self):
        self.assertEqual("I-64", build.route_label("I- 64", build.INTERSTATE, "VA"))
        self.assertEqual("US 9W", build.route_label("US Hwy 9w", build.US_ROUTE, "NY"))
        self.assertEqual("US 9", build.route_label("US Rte 9", build.US_ROUTE, "NY"))
        self.assertEqual("US 17 Bus", build.route_label("US Hwy 17 Bus", build.US_ROUTE, "VA"))
        self.assertEqual("NY 25A", build.route_label("State Rte 25A", build.STATE_ROUTE, "NY"))
        self.assertIsNone(build.route_label("State Rte", build.STATE_ROUTE, "NY"))
        self.assertIsNone(build.route_label(None, build.STATE_ROUTE, "NY"))

    def test_place_names(self):
        expected = {
            "Norfolk city": "Norfolk",
            "Carson City": "Carson City",
            "Fond du Lac city": "Fond du Lac",
            "Pimmit Hills CDP": "Pimmit Hills",
            "Adjuntas zona urbana": "Adjuntas",
            "Nashville-Davidson metropolitan government (balance)": "Nashville-Davidson",
        }
        self.assertEqual(expected, {name: build.place_name(name) for name in expected})


class EncodingTest(unittest.TestCase):
    def test_numbers_of_every_length(self):
        numbers = [0, 1, 127, 128, 16_383, 16_384, 2_097_151, 2_097_152, 268_435_455, 268_435_456, 2**32]
        packed = build.zlib.compress(build.varints(numbers))
        self.assertEqual(numbers, list(build.PackReader._numbers(packed)))

    def test_tiles_wrap_at_the_date_line(self):
        self.assertEqual(build.tile_of(52.0, -180.0), build.tile_of(52.0, 180.0))
        south, west = build.tile_origin(build.tile_of(36.85, -76.28))
        self.assertTrue(south <= 36.85 < south + 0.25 and west <= -76.28 < west + 0.25)

    def test_shapes_across_the_date_line_land_in_both_tiles(self):
        tiles = build.defaultdict(list)
        build.scatter(np.array([shapely.linestrings([[179.9, 52.1], [180.0, 52.1]])], dtype=object), tiles)
        self.assertEqual({build.tile_of(52.1, 179.9), build.tile_of(52.1, -179.99)}, set(tiles))
        self.assertTrue(all(math.isfinite(shapely.length(line)) for lines in tiles.values() for line in lines))


if __name__ == "__main__":
    unittest.main()
