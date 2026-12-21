# StudioPaint

Open-source drawing app for Android tablets with an active pen (GPL-3.0-or-later).
Status: M0 vertical slice. CI compiles it and the unit tests pass; not yet tested on a tablet.
Download: see the Releases page (debug APKs, testing only).

Build: install JDK 17 and the Android SDK, then `gradle :app:testDebugUnitTest :app:assembleDebug`
(or push to GitHub: `.github/workflows/build.yml` builds it and uploads the APK).
