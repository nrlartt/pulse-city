import argparse
import base64
import re
import shutil
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

from PIL import Image


site = Path(__file__).resolve().parent
root = site.parent
release = root / ".release" / "media"
captures = release / "captures"
distribution = site / "dist"
media = distribution / "media"


def webp(source, name, max_width):
    with Image.open(source) as image:
        image = image.convert("RGB")
        image.thumbnail((max_width, 2400), Image.Resampling.LANCZOS)
        image.save(media / name, "WEBP", quality=89, method=6)


def build(preview):
    demo = release / "pulse-city-demo.mp4"
    poster = release / "store" / "demo-poster.png"
    android_build = (root / "app" / "build.gradle.kts").read_text(encoding="utf-8")
    version = re.search(r'versionName\s*=\s*"(\d+\.\d+\.\d+)"', android_build)
    if version is None:
        raise ValueError("Pulse City release version is missing")
    tag = f"v{version.group(1)}"
    apk = root / ".release" / tag / f"pulse-city-{tag}.apk"
    if not preview:
        for source in (demo, poster, apk):
            if not source.is_file():
                raise FileNotFoundError(source)

    media.mkdir(parents=True, exist_ok=True)
    for filename in ("index.html", "privacy.html", "terms.html", "styles.css", "main.js", "OFL-Manrope.txt"):
        shutil.copyfile(site / filename, distribution / filename)

    assets = root / "app" / "src" / "main"
    shutil.copyfile(assets / "res" / "font" / "manrope.ttf", media / "manrope.ttf")
    identity = (root / "proxy" / "src" / "identity.ts").read_text(encoding="utf-8")
    icon = re.search(r'const launcherWebp = "([A-Za-z0-9+/=]+)";', identity)
    if icon is None:
        raise ValueError("Pulse City identity icon is missing")
    (media / "icon.webp").write_bytes(base64.b64decode(icon.group(1), validate=True))
    for scene in ("coast", "alpine", "aurora", "eclipse"):
        webp(assets / "assets" / "artwork" / f"{scene}.webp", f"{scene}.webp", 1440)

    home = captures / "home.png"
    webp(home, "home.webp", 780)
    with Image.open(home) as screen:
        width, height = screen.size
        widget = screen.crop((round(width * .058), round(height * .036), round(width * .716), round(height * .114)))
        widget.convert("RGB").save(media / "widget.webp", "WEBP", quality=94, method=6)

    alpha = captures / "alpha.png"
    if not alpha.is_file():
        alpha = root / "docs" / "screenshots" / "v1.2" / "alpha.png"
    webp(alpha, "alpha.webp", 780)
    if poster.is_file():
        webp(poster, "demo-poster.webp", 1440)
    if demo.is_file():
        shutil.copyfile(demo, media / demo.name)
    if apk.is_file():
        shutil.copyfile(apk, media / "pulse-city.apk")

    for screen in ("04-wallpaper-studio", "05-local-weather", "06-my-district"):
        file = release / "store" / f"{screen}.png"
        if file.is_file() or not preview:
            webp(file, f"{screen}.webp", 780)

    if not preview:
        with ZipFile(release / "Pulse-City-Site.zip", "w", ZIP_DEFLATED) as archive:
            for file in sorted(distribution.rglob("*")):
                if file.is_file():
                    archive.write(file, file.relative_to(distribution))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Package the Pulse City product page.")
    parser.add_argument("--preview", action="store_true", help="Build the preview before the final video is ready.")
    build(parser.parse_args().preview)
