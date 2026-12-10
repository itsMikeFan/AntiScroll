# AntiScroll

An Android companion app for Instagram that removes the infinite-scroll parts (Reels) while
keeping the reels your friends send you in DMs.

- Opening the **Reels tab** sends you back to your Home feed.
- Reels opened from **Explore, Search, profiles** or links from other apps are blocked the same way.
- Reels shared in **DMs** still play.
- Stories are untouched.

Coming next: blocking the swipe to the next reel in DMs, and covering reels in the home feed.

AntiScroll is free, not affiliated with Meta or Instagram, and keeps everything on your phone.

## How it works

An Android `AccessibilityService` watches only Instagram's screen, works out which screen is
showing from the rules in [`rules/rules.json`](rules/rules.json), and taps the Home tab when you
land on Reels. If it can't recognise a screen, it does nothing (it fails open), so a broken rule
never locks you out of your DMs.

## Install

1. Download `antiscroll.apk` from the [latest release](../../releases/latest) and open it.
   Allow your browser or file manager to install apps when asked.
2. Open AntiScroll and agree to the disclosure.
3. Android 13+: tap **Open App info**, then ⋮ → **Allow restricted settings**.
4. Tap **Turn on in Accessibility** and switch AntiScroll on.
5. Open Instagram and tap Reels. You should land back on your feed.

The app checks GitHub for new releases once a day when opened (or tap **Check now**), verifies
the download's SHA-256 and hands it to Android's installer.

## Fixing detection when Instagram changes

Instagram's view IDs change between versions. The IDs shipped today are **unverified guesses**.

1. In AntiScroll, open Diagnostics and turn on **Inspector mode** (this pauses blocking).
2. In Instagram, open each screen (Home, Reels tab, a DM thread, a reel from a DM, a reel from
   Explore) and tap **Dump screen**.
3. Back in AntiScroll, **Share dumps**. Use the IDs in them to update `rules/rules.json`, and
   add each dump to `rules/golden/com.instagram.android/` named `<SCREEN>__<what>.json`.
4. `./gradlew :core:test` checks every golden dump still classifies correctly.

## Build

Needs JDK 17 and the Android SDK.

```
./gradlew :core:test :app:assembleDebug
```

## Releases

Every push to `main` runs `.github/workflows/release.yml`, which builds a signed APK, publishes
it as release `v0.1.<run number>` with a `.sha256` file, and installed apps pick it up.

It needs four repository secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | `base64 -w0 release.jks` |
| `KEYSTORE_PASSWORD` | the keystore password |
| `KEY_ALIAS` | the key alias |
| `KEY_PASSWORD` | the key password |

Create the keystore once:

```
keytool -genkeypair -v -keystore release.jks -alias antiscroll -keyalg RSA -keysize 4096 -validity 10000
```

Back it up somewhere safe. Android only installs updates signed with the same key, so losing it
means every user has to uninstall and reinstall.
