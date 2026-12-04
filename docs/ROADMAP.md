# AB-Roll — Roadmap & Technology Choices

Free, open-source Android app. Takes one still-shot A-roll video plus user B-roll (images and clips), then outputs a beat-aligned, layered `.mp4`. Everything runs on-device; no cloud, no servers.

**Planning difficulty: 3/10. Whole-project difficulty: 6/10** (most of the risk is in multi-layer rendering with Media3).

**Status (2026-12-04):** M0–M3 code complete; the dev APK is built by CI. M4 export is a placeholder. Next human step: [HIL-02](HIL-02-first-device-test.md).

---

## 1. Roadmap

### M0 — Skeleton
Kotlin/Compose project, CI building a debug APK, a pure-Kotlin `engine` module for the algorithms, and a test media kit (talking head, 6 images, 3 clips) committed under `samples/`.

### M1 — Audio Peak Extractor
Decode the A-roll audio to mono PCM, compute short-time energy and spectral flux, pick peaks adaptively, and return `List<Long>` millisecond timestamps. Unit-tested against WAV files with known beats.

### M2 — Exclusion Zone Canvas
Grab the middle frame of the A-roll and show it full width. One rectangle you can drag and resize by its corners. Save it as normalized `RectF(0..1)` so it does not depend on resolution.

### M3 — Timeline Scheduler
A pure function: (duration, peaks, assets, exclusion rect) → `List<Placement>`. Each placement has start, end, rect and transitions. It enforces the concurrency rules in §3. Fully covered by JVM unit tests.

### M4 — Local Composer
Media3 Transformer composition: A-roll as the base sequence, B-roll as timed overlay layers with fade/scale entrances and exits, original audio kept. Exports H.264/AAC `.mp4` to `Movies/AB-Roll` through MediaStore.

### M5 — MED Polish
Progress bar, cancel, preview of the schedule as a timeline strip, a re-roll button (new random seed), and error handling for unsupported codecs. Tagged `v0.1.0` and released as an APK on GitHub.

### Later (post-MED)
Beat-synced exits, Ken Burns motion on images, face-detected exclusion zone suggestions (ML Kit, on-device), templates, captions, and F-Droid publication. None of these block the MVP.

---

## 2. Chosen Technologies

### Language & UI
Kotlin 2.x, Jetpack Compose with Material 3, a single-activity app. Android Photo Picker (`PickVisualMedia`) selects media without storage permissions. minSdk 29, targetSdk latest, so codec and GL behavior stays predictable.

### Audio Analysis
`MediaExtractor` + `MediaCodec` decode audio to PCM, which is streamed into a pure-Kotlin detector. It uses its own small FFT for spectral flux plus energy rise. Peaks need to clear an adaptive threshold and be at least 250 ms apart. No native code, ML or extra libraries.

### Reference Frame
`MediaMetadataRetriever.getFrameAtTime(duration/2, OPTION_CLOSEST_SYNC)` produces a bitmap for the exclusion-zone canvas. It is downscaled to screen width. The rectangle is stored normalized, so any export resolution maps back exactly.

### Rendering
AndroidX Media3 Transformer with `Composition`. Image B-roll uses timed `BitmapOverlay`/`OverlayEffect`. Video B-roll uses secondary sequences with gaps, merged by `DefaultVideoCompositor`. All of it is GPU-accelerated through OpenGL ES.

### Architecture
Two Gradle modules. `engine` is pure Kotlin (peak math and the scheduler) and is JVM-tested. `app` holds the Compose UI, one ViewModel, and a `media` package of Android decode/render adapters. Background work uses coroutines; there is no dependency-injection framework.

### Quality & Delivery
kotlin.test on JUnit 5 for the engine, including randomized stress tests. GitHub Actions builds every push and refreshes a rolling `dev-build` release APK. The license is Apache-2.0. Signed releases come at M5, with F-Droid later.

---

## 3. B-Roll Concurrency Algorithm ("Budgeted Sweep Scheduler")

### Rules
Every B-roll element **appears and disappears**. On screen at once: usually 1–2, at most 3, and 4 only when all four are small, for at most 5% of runtime. No element covers the exclusion zone.

### Sizes & Durations
Size classes are S (6% of frame area), M (10%) and L (15%), with weights 1, 1.5 and 2. Image durations start at 2.5–4 s and clips at up to 5 s. Durations then stretch up to 2× toward an average of 1.8 on screen. Images are capped at 8 s, and clips never run past their own length.

### Even Distribution
Split the timeline into N equal slots, where N is the number of assets. Each element is centred on its slot's midpoint `(i + 0.5)·T/N`, with ±15% seeded jitter. This spreads the B-roll evenly across the video before beat snapping.

### Beat Snap
Move each ideal start to the nearest audio peak within ±40% of a slot width. If there is no peak in that window, keep the ideal time. Entrances land on beats, and exits snap to the next peak when one is within 400 ms.

### Concurrency Budget
A sweep line tracks the active elements. A new element is accepted when `count < 3` and `weight sum ≤ 4`. A 4th element is accepted only if all four are size S and the time spent at 4 stays under 5%·T.

### Conflict Resolution
If a start breaks the rules, try in this order: shrink its size class, delay it to the next peak after the earliest active exit, then trim its duration. If none of those works, defer the asset to the next free slot.

### Spatial Placement
A 13×13 grid of positions inside a 4% safe margin, minus anything touching the exclusion zone or a co-visible element. The farthest free spot wins. If nothing fits, the shape centre-crops (up to 2×), then scales down to 55% at most.

### Transitions
Entrances use a 250 ms fade with a 0.9→1.0 scale. Exits use a 200 ms fade. Overlapping elements stagger their entrances by at least one beat, so two pieces never pop in on the same frame.

```text
schedule(T, peaks, assets, zone, seed):
  slots = candidateRects(zone)              # grid minus exclusion zone
  for i, a in shuffle(assets, seed):
    t = snap((i+0.5)*T/N - d/2 + jitter, peaks)
    e = snapExit(t + a.duration, peaks)
    while !fits(t, e, a):                   # count<3, weight<=4, 4@S & <5%
      a.size = smaller(a.size) ?: (t = nextPeakAfter(earliestExit(t))) ?: trim(a)
    place(a, t, e, farthestFree(slots, active(t)))
  return placements                         # tests: ≤3 (4 small ≤5%), no overlaps, zone clear
```
