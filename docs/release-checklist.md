# Pulse City release checklist

Run these checks with the exact signed APK intended for release. Record the version, build digest, Android version, and launcher used.

## Build and installation

1. Run the Android unit tests, release lint, and signed release build. Run `npm run check` and `npm test` in `proxy/`.
2. Verify the signing certificate, especially when installing as an update. Check that the APK uses the intended HTTPS proxy. Scan the APK and staged files for credentials and confirm `proxy/.env.example` contains empty key values.
3. Install the signed APK on a device or emulator with OpenGL ES 3. Install Solana Mobile Fake Wallet if needed and begin with a disconnected wallet. [Fake Wallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases/tag/v2.2.1)
4. Open the app and check `/health`, `/city` and the selected pool’s hourly candles. Compare displayed data and attribution with the response. Force a failed refresh and confirm the cached snapshot keeps its observation time. [Live proxy](https://pulse-city-production.up.railway.app/city) · [CoinGecko attribution](https://brand.coingecko.com/resources/attribution-guide)

## Device smoke test

1. Open **City**. Tap a building and a visible activity bubble, then confirm both open their exact pool. Enable **Reduce motion** and verify that city signals remain accessible in the activity list.
2. Apply a style in Android’s live wallpaper picker. On the launcher, tap an unobstructed building or bubble. Switch themes, test **Local weather** with a chosen city, and check that the visible source links open correctly.
3. Add the Radar widget. Confirm its title opens Radar and the featured row opens its exact pool. Share a pool card and confirm that Android Sharesheet receives a legible PNG with data attribution.
4. Add a pool to **My District**. Approve wallet authorization and sign the district message. Verify the **Signed** state, then edit the list and check that it clears the signature. An unfunded test account can sign the district message. A memo transaction requires funds for its network fee. [Mobile Wallet Adapter](https://docs.solanamobile.com/android-native/using_mobile_wallet_adapter)
5. Capture current screenshots and the walkthrough from the validated build. Update the README release link when the APK is available publicly. [Walkthrough script](demo-script.md) · [Android releases](https://github.com/nrlartt/pulse-city/releases)

## Seeker verification

Connect with a wallet that holds a Seeker Genesis Token. In **Settings → Seeker perks**, verify the holder status, then select **Neon Night** in **Styles** and confirm it renders in Android’s launcher. Disconnect the wallet and check that the style locks again. Repeat the verification with an account that has no Genesis Token. [Seeker Genesis Token verification](https://docs.solanamobile.com/solana-mobile-stack/seeker-genesis-token)

## Store distribution

The signed build includes `arm64-v8a`. Before a store release, prepare the listing icon, banner, and previews. Publish and link the publisher’s privacy policy and terms, then complete the publisher profile and identity verification in the distribution portal. [APK requirements](https://docs.solanamobile.com/dapp-store/build-and-sign-an-apk) · [Listing assets](https://docs.solanamobile.com/dapp-store/listing-page-guidelines) · [Publisher portal guide](https://docs.solanamobile.com/dapp-store/submit-new-app)

## Verification record

- The signed app ran on Android 15 with Pixel Launcher. One widget row held the compact card. The title and featured pool opened their intended destinations. Android Sharesheet received an attributed pool card.
- Fake Wallet authorized the app and signed the district message. A previous memo test reached devnet fee-payer validation with an unfunded account. Seeker Genesis Token parsing was checked with mainnet account data and unit tests. Verification on a physical Seeker remains pending.
- A city signal appeared in the app and launcher wallpaper, and tapping its bubble opened the exact pool. Reduce motion stopped automatic animation and kept signals accessible in the list. The pool chart accepted a tap on an hourly close.
- The watched SATINU pool showed a purple roof light and a pool label. Its pool details showed the fitting-out stage for the observed liquidity. The skyline guide displayed the four visual encodings.
- Wallpaper Studio displayed Pacific Coast and Alpine Lake. Switching the selected city from Istanbul to New York changed the reported weather, solar times, time zone, and calendar date. Alpine Lake ran in Pixel Launcher after applying it through Android’s wallpaper picker. Aurora Fjord, Porcelain Dawn, and Eclipse Atlas also ran in Wallpaper Studio and Pixel Launcher.
- Calendar unit tests covered local year rollover, daylight-saving time, observed sunrise and sunset, opposite-hemisphere seasons, and lunar lighting.
- The authenticated local proxy returned live CoinGecko city data and hourly pool candles. The hosted proxy returned its public pool feed and CoinGecko sentiment. The signed APK passed a scan for configured credentials, environment files, and signing key material.
- Version 1.1.1 installed on a clean Android 15 emulator. Fake Wallet authorized the app on Devnet and My District displayed the result of a new message signature. The production proxy returned 40 CoinGecko pools and the sampled pool returned 24 hourly candles with explicit provider attribution.
- The v1.1.0 local build also connected to Solflare and signed the My District message on Mainnet. Solflare blocked its separate optional memo transaction, and the subsequent fee check stopped an unfunded memo before wallet approval. The Seeker Genesis Token mint and its extensions were verified against live Mainnet data.
- Version 1.2.0 displayed 120 unique pools in Radar. An exact pool-address search found a live pool outside both the city and catalog snapshots and opened its attributed hourly chart. The saved catalog still displayed 120 pools after a restart in airplane mode.
