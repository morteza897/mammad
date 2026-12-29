# NIGHT CAMERA

Offline-first Android camera project for Android 8.0+.

## Initial milestone
- CameraX live preview
- Rear/front camera switching
- Android 8.0+ (API 26) baseline
- GitHub Actions debug build

## Planned processing milestones
Multi-frame capture, alignment, denoising, HDR fusion and detail enhancement will be added incrementally. Final image quality depends on the phone's physical camera sensor and lens; software processing cannot exceed those hardware limits in every scene.

## Build
Run `gradle assembleDebug` with JDK 17 and Gradle 8.9.
