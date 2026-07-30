<div align="center">

<img src="branding/picsift_icon_512.png" width="104" alt="">

# PicSift

**Clean up your photo gallery one month at a time.**

Swipe right to keep, left to bin, up to decide later.
Nothing is deleted until you've reviewed the whole month and pressed the button yourself.

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-00E5A0.svg)](LICENSE)
[![Android 11+](https://img.shields.io/badge/Android-11%2B-00E5A0.svg)](#requirements)
[![No internet permission](https://img.shields.io/badge/network-none-00E5A0.svg)](#privacy)

[**Download the latest APK**](../../releases/latest) · [Privacy](#privacy) · [Build it yourself](#building-from-source)

</div>

---

## Why

You have thousands of photos and you're never going to sort them, because opening the gallery
shows you all of them at once and the task has no edge. PicSift gives it an edge: your library is
cut into months, and a month is 150 photos, and 150 photos is four minutes.

It's a rewrite of an idea [Sponge](https://prismtree.com/sponge-gallery-cleaner/) got right, with the
three things it doesn't have — a filmstrip you can scroll back through to change your mind, a review
screen before anything is deleted, and video trimming.

<!-- SCREENSHOTS: uncomment once tools/screenshots.ps1 has been run.
<div align="center">
<img src="docs/screenshots/months.png" width="30%" alt="Month grid">
<img src="docs/screenshots/sweep.png" width="30%" alt="Sweeping a month">
<img src="docs/screenshots/summary.png" width="30%" alt="Delete review">
</div>
-->

> **Screenshots coming soon** — being captured on a clean device with demo images.

## What it does

**Months, not everything at once.** The home screen is a grid of months with counts, sizes and how
far through each one you are. Finished months tick off and fade back. Sort by date, or by size when
you're hunting for space.

**Swipe to decide.** Right keeps, left bins, up defers to the end of the month. A quick flick works —
you don't have to drag all the way across. Undo is right there in the button row.

**Change your mind.** A filmstrip runs under the card showing what you've already judged, each with
a tick or a cross. Tap any of them to jump back and decide differently.

**Nothing goes without review.** Finishing a month shows you every condemned item as a grid. Tap any
one to rescue it. Only when you press *Move to Trash* does anything happen — and it goes to Android's
own recycle bin, recoverable for 30 days, not a hard delete.

**Videos play while you sweep.** They autoplay muted and loop, with sound one tap away. Trim one
without breaking your rhythm: drag two handles over a strip of frames, confirm, and the export runs
in the background while you carry on. You can also save any single frame as a photo.

<!-- SCREENSHOTS: uncomment once tools/screenshots.ps1 has been run.
<div align="center">
<img src="docs/screenshots/video.png" width="30%" alt="Video card">
<img src="docs/screenshots/trim.png" width="30%" alt="Trim editor">
<img src="docs/screenshots/swipe.png" width="30%" alt="Mid-swipe">
</div>
-->

**Photos only, videos only.** Filter the whole app to one media type when that's the job.

**Privacy mode.** One tap drops the screen to 8% brightness and hides filenames and sizes, for
sorting photos on a train without the person next to you reading along.

**It remembers.** Close the app mid-month and you come back to the exact item you left. Every
decision is written down as you make it.

## Privacy

PicSift **has no internet permission at all.** Not "we promise not to upload" — the app literally
cannot open a network connection, and you can verify that in
[`AndroidManifest.xml`](app/src/main/AndroidManifest.xml). There's no account, no analytics, no
crash reporting, no ads.

It asks for exactly one thing: permission to read your photos and videos, because that's the app.
Deleting goes through Android's own confirmation dialog, so the system asks you before anything
moves — PicSift can't delete behind your back even if it wanted to.

## Requirements

**Android 11 (API 30) or newer.** That's the floor for the system trash API, which is what makes
deletions recoverable instead of permanent.

## Install

Grab the APK from the [latest release](../../releases/latest) and open it on your phone. Android will
ask you to allow installs from your browser or file manager the first time — that's normal for
anything not from the Play Store.

Each release includes a `.sha256` file if you want to check the download.

## Building from source

No Android Studio required if you just want the APK — fork the repo and GitHub Actions builds it on
every push. To build locally:

```bash
git clone https://github.com/<you>/picsift.git
cd picsift
./gradlew assembleDebug     # or: gradle assembleDebug
```

You'll need **JDK 17**. There's no committed Gradle wrapper, so use your own Gradle 8.14+ or let
Android Studio generate one.

Release builds work in a fork too — they come out unsigned unless you supply your own key, rather
than failing.

## How it's built

Kotlin · Jetpack Compose · Material 3 Expressive · Room · Coil 3 · Media3 (ExoPlayer + Transformer) ·
WorkManager

A single module, no dependency-injection framework (there are three injectable objects; a
fifteen-line container does the job), and a domain layer with no `android.*` imports so the logic
that decides what happens to your files is unit-testable on the JVM.

```
domain/     pure Kotlin: month bucketing, sweep state, trim ranges
data/       MediaStore access, Room ledger, trash, frame extraction
feature/    months · sweep · summary
core/       design system, permissions, session settings
work/       background trim export
```

Some design notes, if you're curious:

- **The sweep state has no cursor.** Where you are in a month is *derived* from the recorded
  decisions rather than tracked as an index, so resume, undo and jump-back can't disagree with each
  other.
- **Decisions are written before they're confirmed.** Every swipe hits the database immediately and
  the UI updates optimistically, so the deck never waits on a disk write.
- **The delete pipeline doesn't trust its own result code.** After the system dialog, PicSift
  re-queries MediaStore to find out what was *actually* removed — you can deselect items inside that
  dialog, and assuming otherwise would leave the app lying about what it deleted.
- **Trim exports publish before they condemn.** The original is only marked for deletion after the
  trimmed file exists and is verifiably non-empty.

## Contributing

Issues and pull requests are welcome. Translations especially — every user-facing string lives in
[`strings.xml`](app/src/main/res/values/strings.xml).

Two things worth knowing before you start: unit tests cover the domain layer and are expected to stay
green, and the app must never gain an internet permission.

## Licence

[GPL-3.0](LICENSE). You can use, modify and redistribute this freely — but if you ship a modified
version, you have to publish your source too. That's deliberate: this exists so nobody has to pay a
subscription to delete their own photos.

## Credits

Interaction model inspired by [Sponge](https://prismtree.com/sponge-gallery-cleaner/).
[CleanSweep](https://github.com/loopotto/CleanSweep) (GPL-3.0) was studied as a reference for
MediaStore scanning and swipe mechanics; no code from it is used here.
