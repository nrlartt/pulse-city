# Pulse City

Pulse City turns live Solana liquidity pools into an interactive 3D Android wallpaper. Each building is a pool. Tap one to read its market and risk data, add the token to My District, or open your Solana wallet.

[Product site and demo](https://pulse-city-web-production.up.railway.app) · [Download the signed Android APK](https://github.com/nrlartt/pulse-city/releases/download/v1.2.4/pulse-city-v1.2.4.apk) · [Release notes and checksums](https://github.com/nrlartt/pulse-city/releases/tag/v1.2.4) · [Live city API](https://pulse-city-production.up.railway.app/city)

## Features

Pulse City includes a market radar, a home-screen widget, shareable pool cards, and ten wallpaper styles. Follow the [walkthrough script](docs/demo-script.md) to see the features together.

- **Market Radar** opens in **Alpha**, a shortlist of Solana pools with measurable trading activity. Each signal shows the evidence behind it and the pool’s liquidity. **Explore** offers movers, new pools, activity rankings, and search by symbol, name, token mint, or pool address. Open any result to inspect the exact pool and add its token to **My District**.
- **City activity** highlights a window and lifts a tappable bubble above the matching pool in the city and live wallpaper. Recent sampled buys, heavy hourly activity, new listings, and 24-hour price moves use the same snapshot as Radar. **Settings → Reduce motion** keeps the skyline still and leaves the signals accessible in the City list.
- **My District rooftop lights** mark activity in watched pools. New pools get a three-band scaffold whose filled floors reflect current liquidity, with an outline when the measurement is unavailable. The in-app skyline guide and each new pool’s detail card explain the stages.
- **Pulse City Radar widget** fits in one launcher row and shows how many pools are rising or falling, the highest-volume pool, and the latest observation time. Tap the title to open Radar or the featured pool to inspect it. Add it from City or the Android widget picker.
- **Pool cards** export current pool metrics and available price history through the Android Sharesheet. Each card includes its snapshot time and data attribution.

## Install and test

1. Use an Android 8.0+ device with OpenGL ES 3.0, or an Android Studio emulator. The tested emulator uses Android 15, API 35.
2. Download the `pulse-city-v*.apk` asset from the linked release. For an emulator, also download `fakewallet-v1-release.apk` from the [official Solana Mobile Fake Wallet release](https://github.com/solana-mobile/mobile-wallet-adapter/releases/tag/v2.2.1).
3. Install both on the emulator. Drag the files onto the emulator window or run the commands below. Open Fake Wallet and initialize a test account if prompted.

```sh
adb install fakewallet-v1-release.apk
adb install -r path/to/downloaded-pulse-city.apk
```

4. Open **Pulse City** and let the first live snapshot load. Tap a building or select a pool below the preview. See its hourly price, liquidity, volume and available risk signals. Tap **Add to My District**.
5. Open **My District**, tap **Connect wallet**, and approve authorization in Fake Wallet. Tap **Sign my district**, approve the message, and look for the **Signed** badge. This message signature works with an unfunded test account.
6. Try **Set as wallpaper**, apply it to the home screen, then return to the launcher. Tap an unobstructed building to open its token card. The in-app city supports the same pool selection. Launcher icons can intercept taps and lock-screen behavior depends on the device.
7. To test a network transaction, fund only the test account with devnet SOL from the [Solana Devnet Faucet](https://faucet.solana.com/), open **Wallet → Sign and send memo**, and approve the memo. **View transaction in Solana Explorer** opens the signature returned by the wallet. Devnet is the default wallet network.

On an Android device with a [compatible wallet](https://wallets.solanamobile.com/), select **Settings → Wallet network → Mainnet** and connect that wallet. The **My District** message can be signed without funding the account. Pulse City checks the network fee and available SOL before opening the optional public memo request.

## Screenshots

<img src="docs/screenshots/store/01-home-screen.webp" width="214" alt="Android home screen with the Pulse City Radar widget and Porcelain Dawn live wallpaper" /> <img src="docs/screenshots/store/03-market-radar.webp" width="214" alt="Alpha radar with activity signals and pool liquidity" /> <img src="docs/screenshots/store/04-wallpaper-studio.webp" width="214" alt="Aurora Fjord live preview in Wallpaper Studio" /> <img src="docs/screenshots/store/06-my-district.webp" width="214" alt="A watchlist signed with Solana Mobile Fake Wallet on Devnet" />

These screenshots were captured on Android 15.

## Wallpaper studio

Open **Styles** to choose Market Pulse, Golden Harbor, Blueprint, Midnight, Neon Night, or Porcelain Dawn. The chosen style applies to the in-app city and any active Pulse City wallpaper. **Set as wallpaper** opens Android’s wallpaper picker for first-time setup.

The **Seeker collection** includes Pacific Coast, Alpine Lake, Aurora Fjord, and Eclipse Atlas. Connect a wallet holding a Seeker Genesis Token or SKR to use these four live wallpapers. Review each verification result in **Settings → Seeker perks**.

Enable **Local weather** and choose a city or tap **Use my area**. City search works without location permission. The approximate-location option reads the device’s location on request while the app is visible. The app saves the chosen area locally to update conditions while the wallpaper is visible. **Forget saved area** clears the location and weather cache. When weather is unavailable, the renderer uses the theme’s sky.

The sky uses the selected city’s time zone and sunrise and sunset times. The local calendar and hemisphere guide the seasonal tint, and an estimated lunar cycle influences night lighting. With local weather off, the scene uses the device time zone. CoinGecko’s market signal changes the accent lighting independently of real weather. Weather data comes from Open-Meteo under CC BY 4.0 and is adapted into visual effects. City names come from GeoNames. The free Open-Meteo service is intended for evaluation and noncommercial use. [Open-Meteo attribution and licensing](https://open-meteo.com/en/licence) · [GeoNames](https://www.geonames.org/)

## Run from source

Use JDK 21, Android SDK Platform 37.0, Node.js 22.18+, and an API 35 emulator. The project was scaffolded with `npx solana-mobile@latest create pulse-city-scaffold -t kotlin-compose-minimal --skip-git --skip-install --skip-init`, using the [official Solana Mobile templates](https://github.com/solana-mobile/templates/tree/44efac78c3391a896c84e4521917995bc7f057cf/mobile/kotlin-compose-minimal).

```sh
cd proxy
npm ci
cp .env.example .env               # Windows: Copy-Item .env.example .env
npm run dev                        # Worker at http://127.0.0.1:8787
```

Copy the blank [proxy environment template](proxy/.env.example) to `proxy/.env`. With a paid CoinGecko key, set `COINGECKO_API_KEY`. With a Demo key, set `COINGECKO_DEMO_API_KEY`. The keyless configuration uses public GeckoTerminal pool data and public CoinGecko global data. `npm start` is a Node alternative that loads the same `.env`. The local file is ignored by Git. Keep production credentials in the hosting provider’s secret store.

In the repo root, in a second terminal:

```sh
./gradlew assembleDebug testDebugUnitTest
adb install app/build/outputs/apk/debug/app-debug.apk
```

Use `gradlew.bat` in PowerShell. The debug APK reaches the host’s proxy through `http://10.0.2.2:8787` from an emulator. The release APK uses the hosted HTTPS proxy. To set a different host, export `PULSE_PROXY_URL=https://your-proxy.example` before building. On Windows, `scripts/release.ps1` creates or reuses a locally stored signing key and builds the signed release. Keep its signing key available to install updates with the same package identity.

### Deploy the proxy

From `proxy/`, use `npx wrangler secret put COINGECKO_API_KEY` for a paid key or `npx wrangler secret put COINGECKO_DEMO_API_KEY` for a Demo key, followed by `npm run deploy`. `npm run check` and `npm test` verify the Worker and portable Node adapter. The public demo runs the same proxy on Railway using `proxy/Dockerfile`. Set the credential as a Railway service variable for that deployment. The Android app receives only the proxy’s base URL and public market data.

## How CoinGecko API is used

| Endpoint | Effect in Pulse City |
| --- | --- |
| `/onchain/networks/solana/trending_pools` | Supplies active buildings. 24-hour volume controls log-scaled height, liquidity controls footprint, 24-hour return controls color and emission, and buy/sell counts control roof particles. |
| `/onchain/networks/solana/new_pools` | Adds new pools with scaffold geometry. Higher volume moves buildings toward the center. |
| `/onchain/networks/solana/pools` | Adds pages of top pools to the Radar catalog alongside new and trending pools. |
| `/onchain/search/pools` | Finds Solana pools beyond the catalog by token symbol, name, mint, or pool address. |
| `/onchain/pools/megafilter` | Adds qualifying Solana pools when the configured plan supports it. |
| `/onchain/networks/solana/tokens/{address}/info` | Supplies available GT Score and token authorities for risk badges, cracks, and subtle motion. Missing security fields appear as unavailable. |
| `/onchain/networks/solana/pools/{pool}/trades` | Samples recent trades, allowing a sufficiently large recent buy to trigger a roof flare. |
| `/onchain/networks/solana/pools/{pool}/ohlcv/hour` | Supplies hourly closes for the chosen pool’s chart. |
| `/coins/{id}/ohlc` | Supplies aggregate coin OHLC when a listed token’s pool history is unavailable. The chart identifies this data source. |
| `/onchain/networks/solana/tokens/{address}/pools` | Finds pools for deep links and watchlist tokens outside the current city. |
| `/global/fear_and_greed_chart` · `/global` | Tints street and roof accents from Fear & Greed or 24-hour global market-cap change. |

The city snapshot contains up to 40 featured pools. **Alpha** prefers a recent catalog of up to 120 pools. It can use the city snapshot if the catalog is unavailable or saved. Alpha marks saved data and expires signals after 30 minutes. **Explore** combines the catalog and city snapshot, and searches the live market for matches outside those lists. The proxy caches city snapshots for 90 seconds, catalog pages as a combined snapshot for three minutes, and token security metadata for 30 minutes. Android saves the last city snapshot and Radar catalog for offline use. [CoinGecko API reference](https://docs.coingecko.com/reference/endpoint-overview)

Pulse City credits the providers used for market data, on-chain signals and charts beside the displayed information. The city platform carries a tappable credit in the Android live wallpaper. The widget, My District, Radar, pool details and shared pool cards also display the applicable data sources. [CoinGecko attribution guide](https://brand.coingecko.com/resources/attribution-guide)

## How Solana Mobile is used

- **Mobile Wallet Adapter.** The official Kotlin template’s Seeker Connect SDK uses MWA for wallet authorization, signing the current district, and signing and submitting a Solana Memo transaction. Mainnet is available in Settings. Market pools always follow Solana mainnet. The production host serves a Digital Asset Links statement for the release signing certificate. [Solana Mobile MWA guide](https://docs.solanamobile.com/android-native/using_mobile_wallet_adapter)
- **Native live wallpaper.** A `WallpaperService` and the in-app preview share an instanced OpenGL ES 3 renderer. Launcher offsets affect parallax. Draws pause offscreen, target 30 fps, and refresh market data at the configured visible interval. Android’s 15-minute WorkManager minimum applies in the background.
- **Seeker collection.** Two read-only checks on Solana mainnet verify Seeker Genesis Token group and metadata pointers and look for a positive balance of the official SKR mint in the connected wallet. Either check can unlock the collection. [Seeker Genesis Token](https://docs.solanamobile.com/solana-mobile-stack/seeker-genesis-token) · [SKR](https://docs.solanamobile.com/solana-mobile-stack/skr)

```mermaid
flowchart LR
    CG[CoinGecko and GeckoTerminal] --> Proxy[Worker API and cache]
    Proxy --> Repo[Android repository and disk cache]
    Repo --> Preview[Compose and OpenGL preview]
    Repo --> Wallpaper[OpenGL WallpaperService]
    Wallpaper -->|Pool deep link| Card[Token card and My District]
    Preview --> Card
    Card --> MWA[Mobile Wallet Adapter]
    MWA --> Wallet[Solana wallet]
    Wallet --> Solana[Solana devnet or mainnet]
```

The low-poly meshes are under [`app/src/main/assets/models`](app/src/main/assets/models). See the [model export instructions](app/src/main/assets/models/README.md) and [implementation decisions](docs/decisions.md).

## Development timeline

Pulse City began on December 8, 2026 with the native Android wallpaper, the first market-driven scene, a CoinGecko proxy, and wallet-signed watchlists. Version 1.1.0 added the widget, Market Radar, and Wallpaper Studio. Version 1.2 expanded pool discovery. Subsequent updates added the Alpha shortlist, SKR and Seeker Genesis Token eligibility, address copying, weather-driven snow cover, and provider-specific data attribution.

The [release checklist](docs/release-checklist.md) records installation, widget and wallet smoke tests on Android 15, proxy verification, and the steps to reproduce them.
