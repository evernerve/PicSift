<div align="center">

<img src="branding/picsift_icon_512.png" width="112" alt="PicSift icon">

# PicSift

**Sift your gallery. Keep what matters, one month at a time.**

</div>

---

PicSift turns the impossible chore of cleaning a 20,000-photo gallery into a series of
four-minute tasks. Your library is split by month; you swipe through one month at a time —
right to keep, left to discard, up to decide later — and nothing is actually deleted until
you review the whole month's discard pile and press the button yourself.

Videos play inline while you sweep, and can be trimmed on the spot without breaking your
rhythm: mark the range you want on a thumbnail scrubber, confirm, and the export runs in
the background while you carry on to the next item.

Everything happens on your device. No account, no uploads, no network permission at all.

## Status

**Planning complete; implementation not started.** See [`PLAN.md`](PLAN.md) for the full
architecture, stack rationale, screen specs, and staged delivery schedule, and
[`SETUP.md`](SETUP.md) for the one-time environment setup.

| Stage | Contents | State |
|---|---|---|
| — | Plan, branding, launcher icon | ✅ Done |
| 1a | Gradle + CI scaffold · permissions · MediaStore scan · month bucketing + tests | ✅ Done |
| 1b | Room decision ledger · Coil thumbnails · month grid home screen | ✅ Done |
| 1c | Card deck · filmstrip · gestures · skip pile · undo | ✅ Done |
| 1d | Month summary · rescue · batch trash via system recycle bin | ✅ Done |
| 2 | Video items · inline preview playback | ✅ Done |
| 3 | Trim sheet · background export · frame grab | ✅ Done |
| 4 | Motion polish · stats · onboarding · release signing | ⏳ Next |

## Building

There is no committed Gradle wrapper — the wrapper JAR is a binary that couldn't be
generated in the authoring environment. CI provisions Gradle itself via
`gradle/actions/setup-gradle`, so `gradle assembleDebug` works there without one. Push to
`main` and the debug APK appears as a workflow artifact named `picsift-debug-apk`.

Installing it on a phone over USB:

```powershell
adb install -r picsift-<run>-<sha>.apk

# Everything the app logs, filtered to just its process. Note the .debug suffix: debug
# builds use applicationId com.raef.picsift.debug so they can coexist with a release build.
adb logcat --pid=$(adb shell pidof com.raef.picsift.debug)

# If it crashed on launch and there is no live process to attach to:
adb logcat -b crash -d
```

## Design principles

1. **Nothing is destroyed without a review step.** Every swipe is reversible until you
   commit a month, and committing routes through Android's own 30-day trash rather than a
   hard delete.
2. **Chunking is the feature.** The swipe gesture gets the attention, but what actually
   makes a huge gallery tractable is never being shown more than one month of it.
3. **Progress is permanent.** Close the app mid-month and you resume on the exact item you
   left, because every decision is written to a durable ledger, not held in memory.
4. **The photo is the loudest thing on screen.** True-black surfaces, minimal chrome, and
   feedback tints that live in the margins rather than over the image.

## Tech

Kotlin · Jetpack Compose · Material 3 Expressive · Room · Coil 3 ·
Media3 (ExoPlayer + Transformer) · WorkManager · Android 11+ (API 30–36)

Dependency injection is a fifteen-line hand-rolled container, not Hilt — see the revision note
in `PLAN.md` §2.7 for why.

Full rationale for each choice — including why not Flutter — is in
[`PLAN.md` §2](PLAN.md#2--stack--the-choices-and-the-arguments).

## Branding

The launcher icon is generated, not hand-drawn, so the vector drawables and every raster
density are guaranteed to stay in sync:

```bash
python3 tools/icon/gen_icon.py
```

The script measures the artwork's true extent and auto-scales it to fit Android's 66dp
adaptive-icon safe circle, then emits the mipmap PNGs, the adaptive foreground/background
vectors, and a themed-icon monochrome layer.

## Prior art

The interaction model is modelled on [Sponge](https://prismtree.com/sponge-gallery-cleaner/)
by PrismTree, which got the core loop right. PicSift adds the three things Sponge lacks: a
filmstrip that lets you revisit and change earlier decisions, a per-month review screen
before anything is deleted, and video trimming.

[CleanSweep](https://github.com/loopotto/CleanSweep) (GPL-3.0) was studied as a reference
for MediaStore scanning and swipe-deck mechanics. No code from it is used here.
