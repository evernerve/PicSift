<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/media/hero-dark.png">
  <img src="docs/media/hero-light.png" width="100%" alt="PicSift. Clean up your gallery, one month at a time. Three phones show the month grid, the sweep and the trim editor.">
</picture>

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-00E5A0.svg)](LICENSE)
[![Build](https://github.com/evernerve/PicSift/actions/workflows/android.yml/badge.svg)](../../actions/workflows/android.yml)
[![Android 11+](https://img.shields.io/badge/Android-11%2B-00E5A0.svg)](#requirements)
[![No internet permission](https://img.shields.io/badge/network-none-00E5A0.svg)](#privacy)

[**Releases**](../../releases) · [Demo](#demo) · [Privacy](#privacy) · [Build it yourself](#building-from-source)

</div>

---

## Why

You have thousands of photos and you're never going to sort them, because opening the gallery
shows you all of them at once and the task has no edge. PicSift gives it an edge: your library is
cut into months, and a month is 150 photos, and 150 photos is four minutes.

The month-at-a-time, swipe-to-decide idea comes from
[Sponge](https://prismtree.com/sponge-gallery-cleaner/). PicSift adds a filmstrip you can scroll back
through to change your mind, a review screen before anything is deleted, and video trimming.

## Demo

<a href="docs/media/film.mp4"><img src="docs/media/sweep.webp" width="100%" alt="Cards sweep off a phone: right to keep, left to bin"></a>

**[Watch the 28-second film](docs/media/film.mp4)** (1080p, 60 fps)

<img src="docs/media/store/1.png" width="32%" alt="A month is a tidy size"> <img src="docs/media/store/2.png" width="32%" alt="Right keeps, left bins"> <img src="docs/media/store/3.png" width="32%" alt="Nothing goes unseen">
<img src="docs/media/store/4.png" width="32%" alt="Trim while you tidy"> <img src="docs/media/store/5.png" width="32%" alt="Collect the keepers"> <img src="docs/media/store/6.png" width="32%" alt="No account, no uploads, no internet permission">

The screens are real, captured on an Android 13 emulator with a generated sample gallery
([credits](docs/CREDITS.md), [plain captures](docs/screenshots)). The motion between them is animated
for the film.

## What it does

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/media/screens-dark.png">
  <img src="docs/media/screens-light.png" width="100%" alt="Pick a month, sweep it, finish it, review the bin, move to trash, then on to the next month">
</picture>

**Months, not everything at once.** The home screen offers one month to do next, large, with the rest
of the year below it. Finished months tick off and fade back. Sort by date, or by size when you're
hunting for space.

**Swipe to decide.** Right keeps, left bins, up defers to the end of the month. A quick flick works —
you don't have to drag all the way across. Buttons do the same if you'd rather tap, and undo brings
the last photo back. Two fingers zoom in to check whether a shot is sharp.

**Change your mind.** A filmstrip runs under the card showing what you've already judged, each with
a tick or a cross. Tap any of them to jump back and decide differently.

**Nothing goes without review.** Finishing a month shows you everything marked for deletion as a grid. Tap a
photo to keep it after all, hold it to see it large. Only when you press *Move to trash* does anything
happen — and it goes to Android's own recycle bin, recoverable for 30 days, not a hard delete.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/media/life-dark.png">
  <img src="docs/media/life-light.png" width="100%" alt="Life of a photo: gallery, marked, in review, Android asks, trash. Undo, tap to keep, deny and restore lead back.">
</picture>

**Similar shots, one swipe.** Five tries at the same moment arrive as one card. PicSift puts the
sharpest one with open eyes on top and one swipe keeps it and bins the rest. See all groups at a glance and
pick the one to sift, tap a small picture to look at it large and judge it by itself, or keep a whole group
as it is.

**Quick piles.** Screenshots, exact copies, blurry and dark photos, receipts, memes, and whatever your
chat apps saved, each in its own pile. Mark a whole pile, or tap what can go.

**Search to clean.** Type *sunset by the sea*, or *coffee*, and sweep what turns up. No tags needed, the
app looks at the pictures. In English for now.

**It learns what you usually bin.** Once you have kept and binned at least forty each, a month can start with
the photos you are likely to delete. If your choices show no pattern, it says nothing.

**Ten a day.** If a whole month is still too much, *Today's 10* picks ten neighbours from one month,
preferably the same month in an earlier year. Turn on the daily reminder and PicSift asks once a day,
at the time you choose. It stays quiet when you have already done your ten.

**Big videos first.** A handful of videos usually holds most of the space. *Big videos* lists all of
them, largest first, with length and size. Tap what can go, or hold one to watch it and decide from
there, one after the other. If a video is worth keeping but not worth its size, keep a smaller copy: you
see the expected size first, and the original waits in the review.

**Videos play while you sweep.** They autoplay muted and loop, with a timeline you can drag, double
speed for the long ones, and sound one tap away. Trim one
without breaking your rhythm: drag two handles over a strip of frames, optionally speed it up (to 4x)
or lower its resolution, confirm, and the export runs in the background while you carry on. You can
also save any single frame as a photo.

**Collages.** Add photos to a collage as you sweep. They are laid out upright, without cropping, and
saved to `Pictures/PicSift`.

**Photos only, videos only.** Filter the whole app to one media type when that's the job.

**Privacy mode.** One tap drops the screen to 8% brightness and hides dates and sizes, for
sorting photos on a train without the person next to you reading along.

**It remembers.** Close the app mid-month and you come back to the exact item you left. Every
decision is written down as you make it.

## Privacy

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/media/privacy-dark.png">
  <img src="docs/media/privacy-light.png" width="100%" alt="Photos move between the gallery, PicSift and the Android trash on the phone. The path to the internet is blocked: no permission.">
</picture>

PicSift **has no internet permission at all.** Not "we promise not to upload" — the app literally
cannot open a network connection, and you can verify that in
[`AndroidManifest.xml`](app/src/main/AndroidManifest.xml). There's no account, no analytics, no
crash reporting, no ads.

For the same reason it cannot look for updates by itself. *View options → Check for updates* shows the
version you have and opens the download page in your browser.

The build check fails if the finished APK asks for `INTERNET`. The libraries it uses add a few
housekeeping permissions (such as reading network state and keeping a background export alive), none
of which can send data.

It asks you for permission to read your photos and videos, because that's the app, and for
notifications only if you turn on the daily reminder.
Deleting goes through Android's own confirmation dialog, so the system asks you before anything
moves — PicSift can't delete behind your back even if it wanted to.

### The models stay on the phone too

Similar shots, piles, search and closed eyes rely on small models that ship inside the app, which is why
the download is about 40 MB. They look at new photos in the background, a thumbnail at a time, and what
they find out is stored on the phone. They only ever suggest: nothing is marked until you swipe or tap,
and favourites are never suggested for deletion.

## Requirements

**Android 11 (API 30) or newer.** That's the floor for the system trash API, which is what makes
deletions recoverable instead of permanent.

## Install

Download the APK from the [latest release](../../releases/latest) and open it on your phone. Android
will ask you to allow installs from your browser or file manager the first time.

## Building from source

No Android Studio required if you just want the APK — fork the repo and GitHub Actions builds it on
every push. To build locally:

```bash
git clone https://github.com/evernerve/PicSift.git
cd PicSift
./gradlew testDebugUnitTest assembleDebug
```

You'll need **JDK 17** and the Android SDK (platform 36). Every push to `main` and every pull request
is also built by GitHub Actions.

Release builds work in a fork too — they come out unsigned unless you supply your own key, rather
than failing.

## How it's built

Kotlin · Jetpack Compose · Material 3 Expressive · Room · Coil 3 · Media3 (ExoPlayer + Transformer) ·
WorkManager · LiteRT

A single module, no dependency-injection framework (there are a handful of shared objects; a
small container does the job), and a domain layer with no `android.*` imports so the logic
that decides what happens to your files is unit-testable on the JVM.

```
domain/     pure Kotlin: month bucketing, sweep state and progress, trim ranges, collage layout, today's ten,
            similar shots, piles, search, learned order
data/       MediaStore access, Room ledger, trash, frame extraction, the picture models
feature/    months · sweep · piles · search · videos · summary
core/       design system, permissions, session settings
work/       background photo scan, video and collage export
```

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/media/architecture-dark.png">
  <img src="docs/media/architecture-light.png" width="100%" alt="Screens use the data layer, the data layer uses Android, and all of them use the plain Kotlin rules, which depend on nothing.">
</picture>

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

- **One model answers four questions.** [TinyCLIP](https://github.com/microsoft/Cream/tree/main/TinyCLIP)
  turns pictures and phrases into directions in the same space. Two photos that point the same way are
  similar shots, a photo close to "a receipt" goes on the receipts pile, a search compares your words
  with every photo, and the learned order is a line drawn through that space. A second pair of tiny models
  finds faces and closed eyes. All of them run on [LiteRT](https://github.com/google-ai-edge/LiteRT),
  which needs no internet permission.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/media/trim-dark.png">
  <img src="docs/media/trim-light.png" width="100%" alt="Trim sequence: record the original as kept, export to a private file, check it, publish it, and only then mark the original for review.">
</picture>

To rebuild the pictures: `docs/diagrams/render.sh` draws the diagrams, `tools/demo` captures the
screens on an emulator, and `tools/film` turns them into the film and stills.

## Contributing

Issues and pull requests are welcome. The app is in English only for now, and its texts sit next to the
screens that show them.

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

The picture model is [TinyCLIP](https://github.com/microsoft/Cream/tree/main/TinyCLIP), the face models
come from Google's MediaPipe. Type is [Inter](https://rsms.me/inter/), icons are from [Lucide](https://lucide.dev). Their licences and
the sources of the sample photos are in [docs/CREDITS.md](docs/CREDITS.md).
