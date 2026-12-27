# Offline map builder

Builds `app/src/main/assets/basemap.mwmap`, the map drawn under the neighborhood
squares. It has roads, open water, place names and route numbers for the 50
states, D.C. and the U.S. territories. The app never downloads map data.

## Updating

`.github/workflows/update-map-data.yml` checks for new files every month and
opens a pull request when there are any. It also runs when this folder changes on
`main`, or by hand from the Actions tab.

- **Settings → Actions → General → Allow GitHub Actions to create and approve pull
  requests** has to be on. Without it the branch is still pushed, and the run
  summary links to it.
- CI on that pull request waits for you to press **Approve and run**.
- GitHub pauses scheduled workflows after 60 days without activity in a public
  repository. Starting it by hand turns it back on.

To build it on your own machine:

```bash
python3 -m venv build/mapdata-env
build/mapdata-env/bin/pip install -r scripts/mapdata/requirements.txt
build/mapdata-env/bin/python scripts/mapdata/build.py build
```

It downloads about 1.4 GB from Census into `build/mapdata` and reuses it next
time. `build.py check` says whether anything is new, and `build.py verify` reads
the finished pack back.

## Sources

Everything comes from the U.S. Census Bureau and is not copyrighted. Census asks
to be named as the source, so the app shows the title stored in the pack.

| Data | Used for |
| --- | --- |
| TIGER/Line primary and secondary roads, one file per state | Roads, route numbers |
| TIGER/Line area hydrography, national GeoPackage | Lakes, rivers, bays, ocean |
| Gazetteer places | Place names, larger places first |

Swamps, glaciers and very small ponds are left out. Local streets are left out
because they would make the app many times larger. The Gazetteer has no places for
American Samoa, Guam, the Northern Marianas or the U.S. Virgin Islands.

`manifest.json` records every source file with its size, date and SHA-256, and the
size, checksum and detail of the pack.

## Size

The pack must fit in 15 MiB. The builder starts with the finest detail and steps
down until it fits. It fails if even the coarsest doesn't. `DETAILS` in `build.py`
lists the steps.

## Format

| Part | Content |
| --- | --- |
| Magic | `MWMAP1` |
| Index length | 4 bytes, big endian |
| Index | tiles per degree, units per degree, title, tile count, then key step and byte length for each tile |
| Tiles | In key order |

The index and each tile are zlib streams of variable-length integers, 7 bits per
byte, low bits first. A tile covers 0.25° × 0.25° and holds water rings, primary
roads, secondary roads and labels. Each point is a zigzag step from the point
before it, in units of 1/20,000° (about 5.5 m), starting from the tile's southwest
corner. Text is a length followed by code points.

`MapPack.kt` is the reader. Shapes run slightly past the edge of their tile so that
no seams show.

## Tests

```bash
cd scripts/mapdata && python -m unittest
```

They publish a tiny release on a local web server and run the whole pipeline on it.
