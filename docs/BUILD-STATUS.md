# Build and test status

Latest development branch: android-port.

## GitHub Actions run 4

Tested commit: 1e20de708d7f7cfec30e3d6a5c8718a7ae443e7a

- npm ci and official model downloads: PASS
- Original npm run check suite: PASS (poses, relay, face tracking, follow camera)
- Android debug compilation: FAIL on the first attempt. The compiler identified the Ktor embedded-server property type, WebSocket text-frame decoding, and disabled Android BuildConfig generation.
- Those compile issues were corrected in commit b4dcfb968cbdbdfd8d93f2194c3479020fb1477c.
- A follow-up CI run is required to confirm the fixes and produce the APK.

## Device and network verification

- Redmi Pad 2 Pro installation and camera/microphone capture: NOT TESTED
- Live MediaPipe inference and GPU stability on the tablet: NOT TESTED
- Tablet-to-PC Wi-Fi pairing and OBS Browser Source: NOT TESTED
- Transparent overlay, reconnect, and unauthorized-client integration tests: NOT TESTED

Do not treat source implementation or a successful CI build as proof of live-device behavior.
