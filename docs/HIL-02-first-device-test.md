# HIL-02 — First Device Test (Gates M0–M3)

This is the first build that runs on your phone. **Nobody has run it on a real device yet.** I could not use an emulator, so your test is the first real one. Expect a bug or two; that's what this round is for.

**Time needed:** about 20 minutes.

---

## 1. Install (on the phone, no computer needed)

1. On the phone, open: **https://github.com/dovskyrick/ab-roll/releases/download/dev-build/ab-roll-dev.apk**
2. Open the downloaded file. If Android asks, allow your browser to *install unknown apps*.
3. Play Protect may warn about an unknown developer. Tap *More details → Install anyway*. This happens because it's a debug build.
4. Every new push refreshes this same link, and updates install over the old version.

- [ ] Installed. Phone model and Android version: `__________`

## 2. Gate M0 — Skeleton

- [ ] The app opens, and the launcher shows the **ab-roll** icon (a frame with two tiles).
- [ ] Rotating the phone doesn't crash the app or lose what you picked.

## 3. Gate M1 — Beats

1. Tap **Choose A-roll video** and pick your talking-head test video (30–60 s, with music or clear speech).
2. Wait for "*N beats found in X s*". A waveform appears with **ticks on top, one per beat**.

- [ ] The ticks roughly match the beats or hits you hear. Your judgment: about 8 of 10 feel right.
- [ ] Time taken for a 60 s video: `____ s` (target < 3 s)
- [ ] Ticks are not too dense: no more than 4 per second, and the detector enforces a 250 ms gap anyway.

## 4. Gate M2 — Exclusion Zone

1. Add **6 photos + 3 short clips** with **Add images / clips**. Thumbnails appear, and you can remove one with ✕.
2. Tap **Next: mark the subject**.

- [ ] The middle frame looks right: not sideways and not stretched. Try one portrait and one landscape video.
- [ ] Dragging inside the box moves it. Dragging a corner resizes it. The box can't leave the frame.
- [ ] Rotate the phone and check that the box stays where you put it.

## 5. Gate M3 — Scheduler (the important one)

Tap **Next: preview timeline**. You'll see the frame with B-roll thumbnails, a ▶ play button, a slider, and a timeline strip: one coloured bar per B-roll item, blue for small, orange for medium, red for large.

Press ▶ and watch the whole video, then check each rule:

- [ ] Every item **fades in and then fades out**.
- [ ] Usually **1–2 on screen**. Never more than 3, except very brief moments of 4 *small* ones.
- [ ] Items are spread over the whole video, with no long empty stretch and no pile-up.
- [ ] Each bar starts on a beat tick.
- [ ] Nothing covers the red dashed box, and items never overlap each other.
- [ ] Press **Re-roll** 3 times. Each result is different and each still follows the rules above.

## 6. Report back

For each problem, go to **Next: export → Copy plan to clipboard** and paste it into the chat. It contains the seed and every placement, so I can reproduce exactly what you saw. Add one line in the format: **gate · what you did · what you expected · what happened**.

Screenshots or a screen recording help a lot for M2 and M3.

## 7. What is intentionally not there yet

- **Export .mp4** is a disabled button. Rendering is milestone M4, the hardest part, and it comes after these gates pass.
- The A-roll shows as a still frame in the preview. That is deliberate; real playback comes with M4.
- Picked media is forgotten when the app is closed.

Once you approve M0–M3, I start M4 (Media3 rendering) and write **HIL-03 — First Export Test**.
