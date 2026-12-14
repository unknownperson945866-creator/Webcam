# Minecraft VTuber Studio for Android

## Current architecture

- Kotlin + Jetpack Compose is the native landscape-first application shell.
- The original Three.js / MediaPipe web engine is served locally by an embedded Ktor HTTP/WebSocket server and loaded in Android WebView at http://127.0.0.1:8417. Loopback is a secure context for browser camera APIs.
- The Gradle asset task runs npm ci, including the original model-download postinstall, then copies the original index.html, all src/ modules, Three.js, lil-gui, MediaPipe Tasks Vision WASM and the three official MediaPipe model bundles into APK assets.
- The Android WebView requests camera and microphone permissions through Android runtime permissions and WebChromeClient.
- The native server listens on port 8417 on the tablet's network interfaces. OBS uses the authenticated URL shown in the OBS & Streaming page.
- The WebSocket protocol preserves the original hello, state, pose, and camera messages. A random pairing token is required for OBS overlay access, API access from the LAN, and WebSocket upgrades.
- Shared settings/skin state and background media are stored under the app's private files directory.

## Build

Requirements: JDK 17, Android SDK platform 36, Android build tools, Node.js 22 and npm.

```bash
npm ci
npm run check
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

The APK is generated at app/build/outputs/apk/debug/app-debug.apk. The Android Gradle task also performs npm ci before bundling assets, so the first Android build requires internet access to fetch npm packages and the official MediaPipe model files. Once built, runtime model inference and avatar rendering are local/offline.

## Tablet and OBS setup

1. Install the debug APK on the tablet.
2. Open the app and grant camera/microphone access when prompted.
3. Keep the tablet and streaming PC on the same Wi-Fi network.
4. Open OBS & Streaming in the app and scan/copy the authenticated overlay URL.
5. In OBS, add a Browser Source and paste the URL. Set the Browser Source dimensions to the stream canvas (for example, 1920×1080).
6. Keep the app open in the foreground while tracking. The app stops camera and microphone capture when Android backgrounds the activity; the local LAN server remains tied to the app process.

## Security

- The controller page is available only through loopback.
- The overlay route, API endpoints and WebSocket require the pairing token.
- Rotating the token disconnects current clients and invalidates old URLs.
- Do not publish the pairing URL; anyone holding it can view the overlay and receive the avatar state.
- The LAN HTTP endpoint is intended for a trusted private Wi-Fi network, not the public internet.

## Device verification limits

A GitHub Actions build cannot prove camera compatibility, GPU delegate stability, sustained frame rate, battery/thermal behavior, tablet Wi-Fi discovery, or OBS Browser Source behavior on a Redmi Pad 2 Pro. Those require installation and live testing on the actual tablet and a PC on the same Wi-Fi. The project must keep those items marked NOT TESTED until that test is completed.
