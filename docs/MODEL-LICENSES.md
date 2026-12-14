# MediaPipe model assets and licensing

The original engine's scripts/get-models.js downloads these unmodified model bundles from Google's official MediaPipe model bucket. The Android Gradle task runs the original npm ci lifecycle, which invokes that script before packaging the assets locally in the APK. Runtime tracking does not download models from the internet.

| File | Official source | Purpose | License |
|---|---|---|---|
| face_landmarker.task | https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task | Face detection, 478-point landmarks and blendshape/expression outputs | Apache License 2.0 |
| pose_landmarker_lite.task | https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task | Low-cost 33-point pose and arm tracking | Apache License 2.0 |
| pose_landmarker_full.task | https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/1/pose_landmarker_full.task | Higher-detail 33-point pose and arm tracking | Apache License 2.0 |

The model paths and versions above are copied from the upstream project's scripts/get-models.js; they are not model files committed to the original Git repository. The official model documentation provides the model cards and describes the face/pose landmark outputs:

- Face Landmarker: https://developers.google.com/edge/mediapipe/solutions/vision/face_landmarker
- Pose Landmarker: https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker
- Apache License 2.0: https://www.apache.org/licenses/LICENSE-2.0

The model-card licensing for the MediaPipe face and pose bundles is Apache 2.0. The Android build packages the official .task artifacts unmodified. Build logs and the final asset inventory should be checked for actual downloaded file sizes and hashes before a release.

## Other bundled runtime components

- @mediapipe/tasks-vision 1.2.3 — npm package, Apache-2.0.
- three 0.187.0 — npm package, MIT.
- lil-gui 0.21.0 — npm package, MIT.
- src/fonts/Monocraft.ttf — Monocraft, SIL Open Font License 1.1; the original src/fonts/Monocraft-LICENSE.txt is preserved.

The upstream project README and source files are retained in this repository. See the package lockfile for exact npm package integrity hashes.
