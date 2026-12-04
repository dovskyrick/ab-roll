# Human-in-the-Loop (HIL) Guide — Shipping the MED

**MED (Minimal Excellent Delivery):** one Android APK that turns *A-roll + B-roll* into a beat-aligned `.mp4` on-device. It must be reliable, simple, and good to look at. Anything else waits.

Your role: **decide, test on a real phone, and approve or reject each gate.** Claude writes the code. You are the quality bar.

---

> **Progress:** §0 decisions are made (Apache-2.0, name `ab-roll`, package `io.github.dovskyrick.abroll`, builds on GitHub Actions). M0–M3 are ready for you to test. Follow **[HIL-02](HIL-02-first-device-test.md)**.

## 0. Before We Start (one-time)

- [ ] **Phone:** an Android 10+ device with USB debugging on. Write down the model here: `__________`
- [ ] **Test kit:** a 30–60 s talking-head video with music or speech peaks, 6 photos (mix portrait and landscape), and 3 short clips (2–8 s).
- [x] **Decide the license:** Apache-2.0.
- [x] **Decide the app name and package id:** `ab-roll`, `io.github.dovskyrick.abroll`
- [x] Builds come from GitHub Actions. Install the APK directly on the phone; no PC is needed (see HIL-02).

---

## 1. Gates (approve each before the next starts)

### Gate M0 — Skeleton
- [ ] CI is green and the APK installs and opens on your phone.
- [ ] The repo layout matches `app / media / engine`.
**Reject if:** the build is flaky or the app crashes on launch.

### Gate M1 — Audio Peaks
- [ ] Run the debug screen on your test video and check that peaks appear as ticks on a waveform.
- [ ] Peaks line up with the beats you hear (your judgment: roughly 8 out of 10 feel right).
- [ ] Analysis of a 60 s video takes **< 3 s**.
**Reject if:** the ticks are random, too dense (more than 4/s), or missing on obvious hits.

### Gate M2 — Exclusion Zone
- [ ] The middle frame shows up sharp and correctly rotated, in both portrait and landscape videos.
- [ ] The rectangle drags and resizes smoothly and cannot leave the frame.
- [ ] The rectangle persists after a screen rotation.
**Reject if:** the frame is sideways or stretched, or the handles are hard to grab.

### Gate M3 — Scheduler (most important to eyeball)
- [ ] Open the timeline strip preview and check every rule below by eye:
  - [ ] Every B-roll item **appears and then disappears**.
  - [ ] **Usually 1–2 items** on screen and **never more than 3**, except brief moments of 4 small ones.
  - [ ] Items are spread evenly from start to end, with no empty minute and no pile-up.
  - [ ] Entrances fall on beats.
  - [ ] Nothing covers the exclusion box, and B-roll items never overlap each other.
- [ ] Press **Re-roll** 3 times and check that each result is different and each is still good.
**Reject if:** any rule is broken even once. Send Claude the seed shown on screen so it can reproduce the case.

### Gate M4 — Export
- [ ] Export your test project and open it in the phone's gallery.
- [ ] Audio is in sync for the whole video, with no drift at the end.
- [ ] Fades are smooth, B-roll is sharp, and there is no black frame at the start or end.
- [ ] Export takes **≤ 2×** the video length on your phone. Record the time: `____`
- [ ] The file plays on a desktop player (VLC) and uploads to one social app.
**Reject if:** there is A/V drift, a crash, a green or corrupt frame, or wrong rotation.

### Gate M5 — MED Release
- [ ] Do the full flow cold (fresh install, no guidance) in under 2 minutes of your own time.
- [ ] Cancel mid-export and check that the app recovers and leaves no broken file.
- [ ] Try a weird input (a 4K/HEVC clip or a very short A-roll) and check that it gives a clear error or works.
- [ ] Read the README out loud. Would a stranger understand it?
- [ ] Approve tag `v0.1.0`.

---

## 2. How to Report Feedback

One line per issue: **gate, what you did, what you expected, what happened, seed or file.**
Example: `M3 · seed 42 · expected max 3 · saw 4 large at 0:21`.

## 3. Scope Guard (say "no" to these until after MED)

Face auto-detect, Ken Burns motion, captions, templates, iOS, cloud anything. If an idea appears, add it to `ROADMAP.md → Later` and move on.

## 4. Definition of Done (MED)

All gates are ticked, the APK is released on GitHub, one real video was exported on your phone that you would actually post, and the docs are current.
