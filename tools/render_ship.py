"""Renders the ship drawn for the website (website/sea.js, SHIP) to a transparent PNG for the app's sea wallpapers.
Run: python3 tools/render_ship.py  ->  app/src/main/res/drawable-nodpi/sea_ship.png"""
import pathlib, re, sys
from playwright.sync_api import sync_playwright

root = pathlib.Path(__file__).resolve().parent.parent
svg = re.search(r"const SHIP = `(.*?)`;", (root / "website/sea.js").read_text(), re.S).group(1)
out = root / "app/src/main/res/drawable-nodpi/sea_ship.png"
out.parent.mkdir(parents=True, exist_ok=True)
W, H = 1040, 800  # 2x the svg viewBox (520 x 400)
html = f"<html><body style='margin:0;background:transparent'><div style='width:{W}px;height:{H}px'>{svg.replace('<svg ', f'<svg width=\"{W}\" height=\"{H}\" ', 1)}</div></body></html>"
with sync_playwright() as p:
    exe = "/usr/bin/google-chrome" if pathlib.Path("/usr/bin/google-chrome").exists() else None
    b = p.chromium.launch(executable_path=exe, args=["--no-sandbox"])
    pg = b.new_page(viewport={"width": W, "height": H})
    pg.set_content(html); pg.wait_for_timeout(300)
    pg.locator("div").screenshot(path=str(out), omit_background=True)
    b.close()
print(out)
