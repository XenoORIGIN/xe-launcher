#!/usr/bin/env python3
"""Draws Xenion's space artwork from NASA imagery already in website/assets/space/:

  - the launcher icon's background layer (the Earth's limb, the Moon and stars)
  - the website icon, favicon and the app_icon.png review shot (same crop a launcher uses)
  - the phone wallpaper used by the 3D phone on the website
  - the base picture for the link-share image (tools/og.html lays the text over it; render it at 1200x630)

Run from the repo root:  python3 tools/render_space_icon.py
Needs Pillow and numpy.
"""
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SPACE = ROOT / "website/assets/space"
DAY = np.asarray(Image.open(SPACE / "earth-day.jpg").convert("RGB")).astype(np.float32) / 255
DATA = np.asarray(Image.open(SPACE / "earth-data.jpg").convert("RGB")).astype(np.float32) / 255
MOON = np.asarray(Image.open(SPACE / "moon.jpg").convert("RGB")).astype(np.float32) / 255


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def sphere_uv(x, y, lat0, lon0):
    """Orthographic inverse: screen (x right, y up, unit sphere) to latitude and longitude, in radians."""
    rho = np.maximum(np.hypot(x, y), 1e-9)
    c = np.arcsin(np.clip(rho, 0, 1))
    lat = np.arcsin(np.clip(np.cos(c) * math.sin(lat0) + y * np.sin(c) * math.cos(lat0) / rho, -1, 1))
    lon = lon0 + np.arctan2(x * np.sin(c), rho * math.cos(lat0) * np.cos(c) - y * math.sin(lat0) * np.sin(c))
    return lat, lon


def sample(tex, lat, lon):
    h, w = tex.shape[:2]
    u = ((lon / (2 * math.pi) + 0.5) % 1.0) * (w - 1)
    v = (0.5 - lat / math.pi) * (h - 1)
    x0, y0 = np.floor(u).astype(int), np.floor(v).astype(int)
    x1, y1 = (x0 + 1) % w, np.minimum(y0 + 1, h - 1)
    fx, fy = (u - x0)[..., None], (v - y0)[..., None]
    return (tex[y0, x0] * (1 - fx) * (1 - fy) + tex[y0, x1] * fx * (1 - fy) + tex[y1, x0] * (1 - fx) * fy + tex[y1, x1] * fx * fy)


def add_earth(img, cx, cy, R, lat0=-60, lon0=100, sun=(-0.45, 0.62, 0.64)):
    """Draws the Earth (day, city lights, clouds, glint, atmosphere) onto img, a float RGB array."""
    H, W = img.shape[:2]
    pad = int(R * 0.12)
    x0, x1 = max(0, int(cx - R - pad)), min(W, int(cx + R + pad))
    y0, y1 = max(0, int(cy - R - pad)), min(H, int(cy + R + pad))
    yy, xx = np.mgrid[y0:y1, x0:x1].astype(np.float32)
    x, y = (xx - cx) / R, -(yy - cy) / R
    r = np.hypot(x, y)
    inside = r <= 1
    z = np.sqrt(np.clip(1 - r * r, 0, 1))
    lat, lon = sphere_uv(x, y, math.radians(lat0), math.radians(lon0))
    day = sample(DAY, lat, lon)
    d = sample(DATA, lat, lon)
    sun = np.array(sun, np.float32); sun /= np.linalg.norm(sun)
    ndl = x * sun[0] + y * sun[1] + z * sun[2]
    lit = np.clip(ndl, 0, 1)
    ocean = (1 - smooth(0.004, 0.03, day.max(-1)))[..., None]
    cl = d[..., 1:2]
    surf = day * 1.35 + np.array([0, 0.012, 0.035], np.float32) * ocean
    surf = surf * (1 - cl * 0.9) + 0.95 * cl * 0.9
    col = surf * (lit[..., None] * 1.25 + 0.012)
    refl = 2 * ndl[..., None] * np.stack([x, y, z], -1) - sun
    spec = np.clip(refl[..., 2], 0, 1) ** 22 * ocean[..., 0] * (1 - cl[..., 0])
    col += np.array([0.85, 0.82, 0.75], np.float32) * (spec * 0.22)[..., None]
    night = (1 - smooth(-0.18, 0.08, ndl)) * (1 - cl[..., 0] * 0.85)
    col += d[..., 0:1] * np.array([1.0, 0.68, 0.36], np.float32) * 1.8 * night[..., None]
    rim = (1 - z) ** 2.6
    sunny = smooth(-0.3, 0.4, ndl)
    col = col * (1 - rim[..., None] * 0.55 * sunny[..., None]) + np.array([0.32, 0.56, 1.0], np.float32) * (0.15 + lit[..., None]) * rim[..., None] * 0.55 * sunny[..., None]
    # atmosphere: a soft blue glow outside the limb
    g = np.clip(1 - (r - 1) / 0.09, 0, 1) ** 3 * (~inside)
    glow = np.array([0.36, 0.62, 1.0], np.float32) * (g * (0.15 + 1.25 * smooth(-0.35, 0.5, x * sun[0] + y * sun[1] + 0.2)))[..., None]
    region = img[y0:y1, x0:x1]
    edge = np.clip((1 - r) * R, 0, 1)[..., None]  # one-pixel antialias at the limb
    region[:] = region * (1 - edge) + np.clip(col, 0, 1.2) * edge
    region += glow


def add_moon(img, cx, cy, R, sun=(-0.75, 0.35, 0.55)):
    H, W = img.shape[:2]
    x0, x1, y0, y1 = int(cx - R - 2), int(cx + R + 3), int(cy - R - 2), int(cy + R + 3)
    yy, xx = np.mgrid[y0:y1, x0:x1].astype(np.float32)
    x, y = (xx - cx) / R, -(yy - cy) / R
    r = np.hypot(x, y)
    z = np.sqrt(np.clip(1 - r * r, 0, 1))
    lat, lon = sphere_uv(x, y, 0.0, 0.0)
    tex = sample(MOON, lat, lon)
    sun = np.array(sun, np.float32); sun /= np.linalg.norm(sun)
    ndl = x * sun[0] + y * sun[1] + z * sun[2]
    col = tex * (smooth(-0.05, 0.6, ndl) * 1.35 + 0.006)[..., None]
    a = np.clip((1 - r) * R, 0, 1)[..., None]
    region = img[y0:y1, x0:x1]
    region[:] = region * (1 - a) + col * a


def space_bg(w, h, seed, star_count, top="#03040A", bottom="#0B1430"):
    rng = np.random.default_rng(seed)
    t = np.linspace(0, 1, h, dtype=np.float32)[:, None, None]
    a = np.array(Image.new("RGB", (1, 1), top).getpixel((0, 0)), np.float32) / 255
    b = np.array(Image.new("RGB", (1, 1), bottom).getpixel((0, 0)), np.float32) / 255
    img = np.broadcast_to(a * (1 - t) + b * t, (h, w, 3)).copy()
    st = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(st)
    for _ in range(star_count):
        px, py = rng.random() * w, rng.random() * h * 0.82
        r = 0.5 + rng.random() ** 5 * 1.7
        v = int(255 * (0.25 + 0.75 * rng.random()))
        warm = rng.random() < 0.3
        d.ellipse([px - r, py - r, px + r, py + r], fill=(v, int(v * 0.92), int(v * 0.8)) if warm else (int(v * 0.85), int(v * 0.9), v))
    st = st.filter(ImageFilter.GaussianBlur(w / 1400))
    return np.clip(img + np.asarray(st).astype(np.float32) / 255, 0, 1)


def to_image(a):
    return Image.fromarray((np.clip(a, 0, 1) * 255 + 0.5).astype("uint8"))


def icon_background(ss=2):
    """432x432: the adaptive icon's background layer. The visible part is the middle 288 px."""
    n = 432 * ss
    img = space_bg(n, n, 11, 150 * ss)
    add_earth(img, 238 * ss, (294 + 540) * ss, 540 * ss)
    add_moon(img, 314 * ss, 142 * ss, 21 * ss)
    return to_image(img).resize((432, 432), Image.LANCZOS)


# The X mark, as in drawable/ic_launcher_foreground.xml (108 dp viewport, same group transform).
X_PATH = [
    [(21.42, 39.70), (49.42, 74.30), (57.58, 67.70), (29.58, 33.10)],
    [(49.42, 33.10), (39.90, 44.86), (48.06, 51.47), (57.58, 39.70)],
    [(32.62, 53.86), (21.42, 67.70), (29.58, 74.30), (40.78, 60.46)],
]
X_SCALE, X_TX, X_TY = 0.86, 12.47, -6.0
X_FILL = (238, 241, 247)


def draw_x(im, px_per_dp, origin=(0, 0), ss=4):
    """Draws the X onto a PIL RGB image whose 108 dp layer starts at origin and measures px_per_dp per dp."""
    w, h = im.size
    layer = Image.new("L", (w * ss, h * ss), 0)
    d = ImageDraw.Draw(layer)
    for poly in X_PATH:
        pts = [((54 + (x - 54) * X_SCALE + X_TX) * px_per_dp + origin[0], (54 + (y - 54) * X_SCALE + X_TY) * px_per_dp + origin[1]) for x, y in poly]
        d.polygon([(p[0] * ss, p[1] * ss) for p in pts], fill=255)
    mask = layer.resize((w, h), Image.LANCZOS)
    im.paste(Image.new("RGB", (w, h), X_FILL), (0, 0), mask)


def rounded(im, radius):
    m = Image.new("L", (im.width * 4, im.height * 4), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, m.width - 1, m.height - 1], radius * 4, fill=255)
    out = im.convert("RGBA"); out.putalpha(m.resize(im.size, Image.LANCZOS)); return out


def wallpaper(w=720, h=1594, ss=1):
    """The 3D phone's wallpaper: the Earth's limb rising from the bottom, the Moon above, stars."""
    img = space_bg(w * ss, h * ss, 5, 300 * ss)
    add_earth(img, w * 0.58 * ss, (h * 0.80 + w * 1.0) * ss, w * 1.0 * ss, lat0=-52, lon0=104)
    add_moon(img, w * 0.24 * ss, h * 0.2 * ss, 30 * ss)
    return to_image(img).resize((w, h), Image.LANCZOS)


def share_base(w=1200, h=630, ss=1):
    """The link-share picture without text: Earth rising on the right, the Moon, stars. Text sits on the left."""
    img = space_bg(w * ss, h * ss, 9, 380 * ss)
    add_earth(img, w * 0.74 * ss, (h * 0.58 + 700) * ss, 700 * ss, lat0=-46, lon0=102)
    add_moon(img, w * 0.86 * ss, h * 0.2 * ss, 38 * ss)
    return to_image(img).resize((w, h), Image.LANCZOS)


def main():
    bg = icon_background()
    bg.save(ROOT / "app/src/main/res/drawable-nodpi/ic_launcher_background.png", optimize=True)

    # What a launcher shows: the middle 72/108 of both layers.
    ppd = 432 / 108
    full = bg.copy(); draw_x(full, ppd)
    crop = full.crop((72, 72, 360, 360))
    crop.resize((512, 512), Image.LANCZOS).convert("RGBA").save(ROOT / "app/src/test/screenshots/app_icon.png", optimize=True)
    icon = rounded(crop.resize((256, 256), Image.LANCZOS), 56)
    fav = rounded(crop.resize((64, 64), Image.LANCZOS), 14)
    for site in ("website", "news-site"):
        icon.save(ROOT / site / "assets/icon.png", optimize=True)
        fav.save(ROOT / site / "assets/favicon.png", optimize=True)

    wallpaper().save(SPACE / "wallpaper.jpg", quality=84, optimize=True, progressive=True)
    share_base().save(ROOT / "tools/og-base.jpg", quality=88, optimize=True, progressive=True)


if __name__ == "__main__":
    main()
