# Ideawood Reel Studio (Android)

Describe a video, get a finished reel. The AI plan, narration, footage and music come from your Reel Studio
(QuoteTube) API, and the video is **rendered on the phone** with a bundled FFmpeg, one scene at a time, so memory
use stays flat for any length. Audio gets the same enhancement chain as Ideawood Studio on the PC:
high-pass, noise removal, voice-clarity EQ, compressor, loudness normalisation (default -14 LUFS), limiter,
and background music that ducks under the voice.

- Android 10+, 64-bit phones (arm64).
- Paste your API key in the app (stored only on the phone; untick "Remember" to not save it).
- Videos are saved to Movies / Ideawood Reel.

## Build
GitHub Actions builds FFmpeg for Android once (cached), then the APK. Download `Ideawood-Reel-Studio.apk` from the
`reel-app` release.

## Licence note
The bundled FFmpeg is built with libx264, so the build is GPL. FFmpeg and x264 source: ffmpeg.org, videolan.org.
This repository contains the full build script (`scripts/build-ffmpeg-android.sh`).
