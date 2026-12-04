# ab-roll

Free, open-source Android app that lays your **B-roll** (images and short clips) over a **talking-head A-roll** video. It syncs B-roll entrances to the beat and keeps the subject clear. **Everything runs on the phone**: the app has no internet permission and uses no cloud services.

> Status: **development build (M0–M3)**. You can already pick media, detect beats, mark the subject and preview the full B-roll timeline. Exporting the `.mp4` comes in M4.

**Download the latest dev build (Android 10+):**
https://github.com/dovskyrick/ab-roll/releases/download/dev-build/ab-roll-dev.apk

## How it works

1. **Pick** an A-roll video and some B-roll. Beats are detected on-device from the audio track.
2. **Mark the subject**: drag a box over the person in the middle frame of the video.
3. **Preview**: the scheduler spreads the B-roll evenly, starts each item on a beat, and keeps 1–2 items on screen (3 at most, rarely 4 small ones). Each item fades in and fades out. Press *Re-roll* for a new layout.
4. **Export** to `.mp4` (milestone M4).

## Project layout

| Module | What it is |
|---|---|
| `engine/` | Pure Kotlin, no Android: `PeakDetector` (spectral-flux onset detection) and `Scheduler` (concurrency-budgeted B-roll timeline and placement). Fully unit-tested on the JVM. |
| `app/` | Jetpack Compose UI and the Android media adapters (`media/`: MediaCodec audio decode and frame grabbing). |
| `docs/` | Roadmap, technology choices, and the human-in-the-loop (HIL) checklists. |

## Build

```bash
./gradlew :engine:test :app:assembleDebug
```

GitHub Actions builds every push and refreshes the `dev-build` release.

## License

Apache-2.0. See [LICENSE](LICENSE).
