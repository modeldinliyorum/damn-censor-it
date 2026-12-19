# Damn, CENSOR IT! 0.2

Offline photo and screen masking for Android 10+. English interface. No account, network permission or cloud processing.

## Install

Download **Damn-Censor-It-debug** from a successful [GitHub Actions run](https://github.com/modeldinliyorum/damn-censor-it/actions/workflows/android.yml). Extract the APK and install it. CI builds are signed with temporary debug keys. A signature mismatch requires uninstalling the earlier build, which clears settings. Exported images stay in the gallery.

## Photo

Select the regions to hide. Tap the style beside each region to choose BETA, LOSER, SHHH or Blur. Choose a photo. Detection runs automatically and shows the masked result. Review it before using **Save copy**. With no matches, try **Retry scan**. **Edit masks** allows optional corrections. Copies are flattened PNGs in Pictures/CENSOR IT. Very large photos may be downscaled.

Nothing is selected initially. Options are Face, Head, Torso, Arms, Legs, Feet, Female waist, Female chest, Female hips and Thighs. The last three female-specific labels identify anatomical targets, not a gender filter. The pose model locates those areas on any visible person. Head includes Face and Legs include Thighs.

## Live

Choose regions and tap **Start live masking**. The accessibility service draws non-interactive overlays and observes scrolling and window changes. It cannot read the accessibility view tree or perform gestures. Approve Android screen sharing for each session. Use the notification or the app to pause, resume and stop. Pause and resume after changing settings. Pausing retains the session. Stop releases it.

- **A · Smooth** (default) tracks individual regions without a transition cover.
- **B · Protective** temporarily blurs the screen while analyzing changes.
- **C · Hybrid** uses temporary blur during scrolling and large scene changes.

The tracker matches a ring of pixels outside each mask between frames and tolerates short detection gaps. Android may capture the overlay itself. Occluded targets, abrupt motion and uniform backgrounds can still cause drift, stale masks or temporary exposure. No zero-exposure guarantee. Secure windows cannot be analyzed. Screen frames are processed in memory only. An overlay does not change the underlying content or recordings made by other apps.

## Build and verification

[GitHub Actions](.github/workflows/android.yml) uses JDK 17, Gradle 8.11.1 and Android SDK 35. Model downloads are [SHA-256 checked](models.sha256) before packaging. Android 12 emulator tests use a [MediaPipe portrait fixture](https://storage.googleapis.com/mediapipe-assets/portrait.jpg) downloaded into the test APK only. Real MIUI 14 latency and tracking should be checked on the Redmi Note 12 Pro Speed Edition.

## License

Application source code is [GPL-3.0-only](LICENSE). Original neon artwork supplied by the project owner. Third-party assets and models remain subject to their respective terms.

- [MediaPipe Tasks Vision](https://github.com/google-ai-edge/mediapipe) 0.10.29, [Apache 2.0](https://github.com/google-ai-edge/mediapipe/blob/master/LICENSE).
- [BlazeFace short range](https://ai.google.dev/edge/mediapipe/solutions/vision/face_detector) and [Pose Landmarker Lite](https://ai.google.dev/edge/mediapipe/solutions/vision/pose_landmarker).
