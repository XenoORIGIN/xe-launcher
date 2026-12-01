#!/usr/bin/env python3
"""Builds Xenion's Earth asset from Natural Earth (public domain). Build-time only, not in the APK.

usage: python3 -I tools/earth_asset.py <ne_land.geojson> <ne_populated_places_simple.geojson> <out_dir>

Writes <out_dir>/land.png (equirectangular land mask, 1-bit, 2048x1024: x = (lon+180)/360, y = (90-lat)/180)
and <out_dir>/cities.csv (lat,lon,rank; rank 1 = biggest).
"""
import json
import sys

from PIL import Image, ImageDraw

W, H = 2048, 1024


def xy(lon, lat):
    return ((lon + 180.0) / 360.0 * W, (90.0 - lat) / 180.0 * H)


def polygons(geom):
    if geom["type"] == "Polygon":
        yield geom["coordinates"]
    elif geom["type"] == "MultiPolygon":
        yield from geom["coordinates"]


def land(path, out):
    img = Image.new("1", (W, H), 0)
    d = ImageDraw.Draw(img)
    for f in json.load(open(path))["features"]:
        for poly in polygons(f["geometry"]):
            for i, ring in enumerate(poly):
                pts = [xy(lon, lat) for lon, lat in ring]
                if len(pts) >= 3:
                    d.polygon(pts, fill=0 if i else 1)
    img.save(out, optimize=True)


def rank(pop):
    if pop >= 5_000_000:
        return 1
    if pop >= 1_000_000:
        return 2
    if pop >= 250_000:
        return 3
    return 4


def cities(path, out, limit=1500):
    rows = []
    for f in json.load(open(path))["features"]:
        p = f["properties"]
        pop = p.get("pop_max") or 0
        lon, lat = f["geometry"]["coordinates"][:2]
        rows.append((rank(pop), -pop, round(lat, 2), round(lon, 2)))
    rows.sort()
    with open(out, "w") as o:
        o.write("lat,lon,rank\n")
        for r, _, lat, lon in rows[:limit]:
            o.write(f"{lat},{lon},{r}\n")


if __name__ == "__main__":
    land_path, places_path, out_dir = sys.argv[1:4]
    land(land_path, f"{out_dir}/land.png")
    cities(places_path, f"{out_dir}/cities.csv")
