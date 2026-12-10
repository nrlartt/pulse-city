# Pulse City product page

Run `python site/build.py` from the repository root with Pillow installed. The build reads the signed APK matching the Android version from `.release/v<version>/pulse-city-v<version>.apk` and product media from `.release/media`, then writes `site/dist/` and `.release/media/Pulse-City-Site.zip`.

The archive contains the complete static site. Serve its contents over HTTP for video playback and the APK download. For a local preview, run `python -m http.server 8765 --directory site/dist` and open `http://localhost:8765/`.

For a Railway deployment, put the archive contents in `dist/` alongside `Dockerfile`, `default.conf.template` and `railway.toml`. From that directory, deploy to a website service with `railway up . --path-as-root --service pulse-city-web`. The container listens on the platform's `PORT` and responds to health checks at `/health`.
