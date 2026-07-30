# PicSift — Environment Setup

Everything here you run once, on Windows. I can't install software on your machine, so
these are the steps I'd otherwise do myself. Nothing below requires you to write code.

Total download: **~12 GB**. Budget 45–60 minutes, most of it unattended.

---

## 1. Install Android Studio (~10–12 GB)

1. Download from <https://developer.android.com/studio> → "Download Android Studio".
2. Run the installer, accept defaults. It bundles **JDK 17** and **adb**, so you don't
   need to install Java separately.
3. On first launch pick **Standard** setup. It will download the SDK, the emulator, and
   platform tools. Accept the licences when prompted.

### Then add two SDK pieces we specifically need

**Tools → SDK Manager → SDK Platforms** — tick *Show Package Details* and install:

- **Android 13.0 (API 33)** → `Google APIs Intel x86_64 Atom System Image`
  *(matches your phone — this is our primary test target)*
- **Android 16 (API 36)** → SDK Platform only
  *(the compile target; we compile against the newest, run on the oldest)*

**SDK Tools** tab — confirm these are ticked:

- Android SDK Build-Tools (latest)
- Android SDK Platform-Tools
- Android Emulator
- **Android Emulator hypervisor driver** *(only appears on Intel CPUs)*

> **Why API 33 and not the newest for the emulator:** your phone is Android 13, and the
> photo-permission model changed meaningfully in Android 14. Testing on 33 means the
> emulator behaves like your actual device. We'll add a second API 36 emulator later
> specifically to exercise the Android 14+ partial-photo-access path, which is a real
> code path I don't want going untested.

---

## 2. Turn on hardware virtualization

Without this the emulator runs at maybe 5% speed — unusable for judging swipe feel.

**In Windows** — open PowerShell **as Administrator**:

```powershell
dism /online /Enable-Feature /FeatureName:HypervisorPlatform /All /NoRestart
dism /online /Enable-Feature /FeatureName:VirtualMachinePlatform /All /NoRestart
```

Then reboot.

**Check it worked** — open Task Manager → Performance → CPU, and look for
**Virtualization: Enabled**. If it says Disabled, it's off in your BIOS/UEFI: reboot into
firmware settings and enable `Intel VT-x` / `SVM Mode` (AMD).

> If you run Docker Desktop or WSL2, virtualization is already on and you can skip this.

---

## 3. Create the emulator

**Tools → Device Manager → Create Virtual Device**:

| Setting | Value | Why |
|---|---|---|
| Device | **Pixel 7** | 1080×2400, 6.3" — close to a real modern phone, and the aspect ratio the card deck is tuned for |
| System image | **Tiramisu, API 33, x86_64, Google APIs** | Matches your phone |
| Graphics | **Hardware — GLES 2.0** | Software rendering makes the animations lie to you |
| RAM | **4096 MB** | We'll be holding decoded bitmaps |
| Internal storage | **8 GB** | The generated test gallery needs room |

Name it `picsift_a13`.

> **Important caveat about the emulator:** it is excellent for layout, logic, permission
> flows and crash-hunting. It is **not** trustworthy for judging animation smoothness or
> haptics — it renders on your desktop GPU and has no vibration motor. Gesture feel gets
> judged on the phone. That's what step 4 is for.

---

## 3a. The fast loop (once the phone is plugged in)

With the phone connected over USB, one command does everything:

```powershell
cd "C:\Users\raefl\Projects\Claude\Gallery-Cleaner"
.\tools\install.ps1
```

It finds `adb`, checks the phone is authorised, locates the newest PicSift build, installs it, and
launches it. It handles the GitHub artifact `.zip` for you — you don't need to unzip anything, just
leave the download in your Downloads folder.

| Command | What it does |
|---|---|
| `.\tools\install.ps1` | Install newest build and launch |
| `.\tools\install.ps1 -Logs` | Install, launch, then stream the app's log until Ctrl+C |
| `.\tools\install.ps1 -Crash` | Print the last crash trace — run this when the app dies on launch |
| `.\tools\install.ps1 -Apk path\to\file.apk` | Install one specific file |

**If PowerShell refuses to run it**, scripts are blocked by default. Allow local scripts once:

```powershell
Set-ExecutionPolicy -Scope CurrentUser RemoteSigned
```

**Optional, removes the last manual step.** Install GitHub CLI (~12 MB) and the script downloads the
CI artifact itself, so you never touch a browser:

```powershell
winget install GitHub.cli
gh auth login
```

After that, `.\tools\install.ps1` goes from *push* to *running on the phone* with nothing in between.

**Optional: go wireless.** Once connected by cable:

```powershell
adb tcpip 5555
adb connect <your-phone-ip>:5555   # find the IP in Settings → About → Status
```

Then unplug. The script works exactly the same over Wi-Fi.

---

## 3b. Installing an APK — the two routes

### Route A: straight onto the phone, no PC tools at all

Fastest way to just *see* the app. Everything the app reports on screen is readable this way.

1. On the **phone**, open a browser and go to your repo → **Actions** → the latest green run.
2. Under **Artifacts**, tap `picsift-debug-apk`. GitHub will ask you to sign in; artifacts on a
   private repo need an authenticated session.
3. It downloads a **.zip**. Open it with the phone's Files app and extract the `.apk` inside.
4. Tap the `.apk`. Android will warn about installing from an unknown source — allow it for
   your browser or Files app when prompted, then install.

Limitation: no logs. If the app crashes on launch you get "PicSift keeps stopping" and
nothing else, which tells neither of us anything useful. That's what Route B is for.

### Route B: `adb` from the PC (~10 MB)

**What `adb` is:** Android Debug Bridge — a single command-line program that runs on your PC
and talks to a plugged-in phone over USB. It can install apps, stream the phone's live system
log, and copy files. It is *not* part of Android Studio; it ships in a small standalone zip
called **SDK platform-tools**.

**Install it:**

1. Download <https://dl.google.com/android/repository/platform-tools-latest-windows.zip>
2. Unzip it to a simple path — `C:\platform-tools` is fine. There's no installer; the zip
   *is* the installation.

**Where you run the commands:** in **PowerShell on your PC**, not on the phone. Press
`Win + X` and choose *Terminal* (or *Windows PowerShell*).

**Then, with the phone plugged in and USB debugging on (step 4 below):**

```powershell
cd C:\platform-tools

.\adb.exe devices          # should list your phone as "device"
.\adb.exe install -r "C:\Users\raefl\Downloads\picsift-1-abc1234.apk"
```

The leading `.\` matters in PowerShell — it means "the adb.exe in this folder". Without it
PowerShell looks only on the system PATH and reports that `adb` isn't recognised.

To make `adb` work from any folder, add it to your PATH once:

```powershell
[Environment]::SetEnvironmentVariable(
  "Path", $env:Path + ";C:\platform-tools", "User")
```

Then close and reopen the terminal, and plain `adb devices` works anywhere.

**Reading logs while the app runs:**

```powershell
adb logcat --pid=$(adb shell pidof com.raef.picsift.debug)

# Or, if it crashed and there's no live process to attach to:
adb logcat -b crash -d
```

---

## 4. Set up your phone for direct install

1. On the phone: **Settings → About phone → tap "Build number" seven times** to unlock
   Developer options.
2. **Settings → System → Developer options → USB debugging: on**.
3. Plug it into the PC. A dialog appears on the phone — tick *Always allow* and accept.
4. Verify from PowerShell:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices
```

You should see your device listed as `device` (not `unauthorized`).

Once this works, Android Studio's Run button can target the phone directly and installs
take about 10 seconds — far faster than downloading an APK from CI.

---

## 5. Create the GitHub repository

You have Git installed (`C:\Program Files\Git`) but not the GitHub CLI, so the repo gets
created in the browser and connected from the terminal.

1. Go to <https://github.com/new>.
2. Name: **`picsift`**. Visibility: **Private** is fine — GitHub Actions works on private
   repos with a generous free allowance, far more than we'll use.
3. **Do not** initialise with a README, `.gitignore`, or licence — this folder already has
   files and an empty Git repo, and pre-seeding causes an annoying first-push conflict.
4. Then, in PowerShell:

```powershell
cd "C:\Users\raefl\Projects\Claude\Gallery-Cleaner"

git config user.name  "Raef"
git config user.email "raeflarbi55@gmail.com"

git add .
git commit -m "chore: project plan, branding, and PicSift launcher icon"

git branch -M main
git remote add origin https://github.com/<your-username>/picsift.git
git push -u origin main
```

Replace `<your-username>`. Git will open a browser window to authenticate the first time.

> I've set the default branch to `main` rather than `master` because the CI workflow and
> every branch-protection default assumes `main`.

**The CI workflow comes with Stage 1, not now.** A workflow file pushed before there's a
Gradle project to build would just give you a red ✗ on your first commit for no reason.

---

## 6. Verify everything (do this before we start Stage 1)

Run each and tell me the result — if something's off, it's much cheaper to find it now
than halfway through a build:

```powershell
# 1. JDK bundled with Android Studio
& "$env:LOCALAPPDATA\Programs\Android Studio\jbr\bin\java.exe" -version   # expect 17.x

# 2. adb sees your phone
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices

# 3. the emulator exists
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -list-avds        # expect picsift_a13

# 4. git is wired up
git remote -v
```

Plus one manual check: **boot the emulator and confirm it reaches the home screen in
under about 60 seconds.** If it takes minutes, virtualization isn't actually on and step 2
needs revisiting.

---

## What happens next

Once you've confirmed the above, Stage 1 begins:

1. I scaffold the Gradle project and the GitHub Actions workflow.
2. I write the generated test gallery — around 800 synthetic photos and videos across 18
   months, deliberately including the awkward cases (no EXIF date, wrong timezone, 4K
   video, zero-byte files, extreme aspect ratios) — plus a one-command script that pushes
   it into the emulator.
3. I build the month grid, the card deck, the filmstrip, the summary, and the trash
   pipeline, tests first.
4. You install it on the phone and tell me where the feel is wrong.

---

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| Emulator boots to a black screen | Graphics set to Software. Edit the AVD → Graphics → Hardware. |
| Emulator painfully slow | Virtualization off. Revisit step 2, including the BIOS check. |
| `adb devices` shows `unauthorized` | The phone's RSA prompt wasn't accepted. Unplug, replug, watch the phone screen. |
| `adb` shows nothing at all | Windows needs the OEM USB driver, or the cable is charge-only. Try a different cable first — it's the usual culprit. |
| `git push` rejected, "fetch first" | The GitHub repo was created *with* a README. Fix: `git pull --rebase origin main`, then push again. |
| Gradle sync fails, "Unsupported class file major version" | Android Studio is using a JDK other than its bundled 17. Settings → Build Tools → Gradle → Gradle JDK → pick the bundled `jbr`. |
