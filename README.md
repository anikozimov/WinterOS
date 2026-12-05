# WinterOS 1.0 – Full Winter Experience

Native Kotlin Android app that draws realistic snowfall on a transparent overlay above
other apps. Package `com.winteros`, min SDK 26, target/compile SDK 35, no third-party
dependencies (framework APIs only).

## Features
- **5 modes with different rendering**: Classic (round flakes + crystals), Soft (few large blurry
  flakes), Blizzard (motion streaks, gusting wind, haze), Night (dark vignette, twinkling
  flakes), Magical (pastel glowing orbs and rotating sparkles).
- Snow engine: depth layers (near/far), size/speed/opacity variation, natural sway, wind
  intensity + direction (left / variable / right), density and speed sliders, pause/resume.
- Control panel: live preview, Start/Stop, mode picker, sliders, switches, frosted-glass
  cards, light/dark/system theme, English and Uzbek.
- Motion effects (accelerometer): tilt drifts the snow, shaking swirls it.
- Performance mode (30 FPS, 30 % fewer flakes), Battery saving (24 FPS, half the flakes,
  motion sensor off), Automatic optimization (lowers flake count when frames drop, follows
  Android Battery Saver).
- Foreground notification with **Pause/Resume** and **Stop** actions; Android 13+ notification
  permission and overlay permission are handled step by step.
- All settings persist; Alpha 0.2.0 settings are migrated.

## Build the APK with GitHub Actions (from a phone)
1. Create a new **empty** GitHub repository (github.com → New repository).
2. Upload the contents of this folder so that `settings.gradle.kts`, `app/` and `.github/`
   are in the **root** of the repo (see "Uploading" below).
3. Open the **Actions** tab → *Build WinterOS APK* → **Run workflow** (it also runs on every push).
4. When the run turns green, open it and scroll to **Artifacts** → download
   **WinterOS-1.0-debug-APK**. It is a ZIP that contains `app-debug.apk`.
5. Extract the ZIP, open the APK, allow "install unknown apps" for your file manager, install.

The debug APK is signed with a fixed key (`app/winteros-debug.keystore`), so each new build
installs over the previous one without uninstalling.

### Uploading from a phone
- Easiest: GitHub website in "Desktop site" mode → *Add file → Upload files* → extract the ZIP
  first and upload **folders and files** (the hidden `.github` folder must be included; if your
  file manager hides it, create the file in the browser via *Add file → Create new file* with
  the name `.github/workflows/android.yml` and paste the workflow contents).
- Alternative: Termux (`pkg install git`) → `git init`, `git add .`, `git commit`,
  `git remote add origin <url>`, `git push -u origin main`.

### Optional: signed release APK
Add these repository secrets (Settings → Secrets and variables → Actions):
`WINTEROS_KEYSTORE_BASE64` (your .jks encoded with `base64`), `WINTEROS_KEYSTORE_PASSWORD`,
`WINTEROS_KEY_ALIAS`, `WINTEROS_KEY_PASSWORD`. The workflow then also uploads
**WinterOS-1.0-release-APK**. Without the secrets the release steps are skipped.

## Honest platform limits
- The snow is a click-through overlay. Android does not let apps read other apps' content or
  launcher icon positions, so snow cannot settle on icons or app UI.
- Android hides overlays on some secure screens (lock screen, some banking/permission dialogs).
- Android 12+ may show a one-time "displaying over other apps" system hint.
- Some manufacturers (Samsung One UI, Xiaomi…) aggressively stop background apps. If snow
  disappears, set the app's battery usage to *Unrestricted*.
- If notification permission is denied, snow still works; the foreground notification is then
  hidden by Android and you stop the snow from the app.

## Local build
JDK 17, Android SDK 35, Gradle 8.9: `gradle :app:assembleDebug`
(or open in Android Studio Ladybug or newer).
