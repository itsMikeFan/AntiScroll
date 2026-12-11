# AntiScroll

An Android companion app for Instagram that removes the infinite-scroll parts (Reels) while
keeping the reels your friends send you in DMs.

- Opening the **Reels tab** sends you back to your Home feed.
- Reels opened from **Explore, Search, profiles** or links from other apps can be blocked the same
  way (off by default until detection is verified on a real phone).
- Reels shared in **DMs** still play.
- Stories are untouched.

Coming next: blocking the swipe to the next reel in DMs, and covering reels in the home feed.

AntiScroll is free, not affiliated with Meta or Instagram, and keeps everything on your phone.

## How it works

An Android `AccessibilityService` watches only Instagram's screen, works out which screen is
showing from the rules in [`rules/rules.json`](rules/rules.json), and taps the Home tab when you
land on Reels. If it can't recognise a screen, it does nothing (it fails open), so a broken rule
never locks you out of your DMs. Only views actually on screen count, and tab clues only count inside
the bottom navigation bar. If blocking looks wrong (3 bounces in 20 seconds, or a bounce followed at once
by your profile or Messages), it pauses itself for 10 minutes and offers to save the screen that caused it.
A notification has a one-tap **Pause 15 min**.

## Install

1. Download the `AntiScroll-….apk` from the [latest release](../../releases/latest) and open it.
   Allow your browser or file manager to install apps when asked.
2. Open AntiScroll and agree to the disclosure.
3. Android 13+: tap **Open App info**, then ⋮ → **Allow restricted settings**.
4. Tap **Turn on in Accessibility** and switch AntiScroll on.
5. Open Instagram and tap Reels. You should land back on your feed.

The app checks GitHub for a new release each time it opens (or tap **Check now**), verifies the
download's SHA-256 and hands it to Android's installer.

## TikTok (in progress)

TikTok support is being built in steps (plan: For You and Following send you to Inbox; only videos sent to you in
messages play). Step 1 only watches TikTok so Inspector can dump its screens: nothing in TikTok is blocked yet.
TikTok's view IDs are obfuscated, so its rules will match tab labels by text and screen position.

## Fixing detection when Instagram changes

Instagram's view IDs change between versions. The IDs shipped today are **unverified guesses**.

1. In AntiScroll, open Diagnostics and turn on **Inspector mode** (this pauses blocking).
2. In Instagram, open each screen (Home, Reels tab, a DM thread, a reel from a DM, a reel from
   Explore) and tap the blue **Dump screen** button, or **Dump screen** in AntiScroll's notification.
3. Back in AntiScroll, **Share dumps**. Use the IDs in them to update `rules/rules.json`, and
   add each dump to `rules/golden/com.instagram.android/` named `<SCREEN>__<what>.json`.
4. `./gradlew :core:test` checks every golden dump still classifies correctly.

## Build

Needs JDK 17 and the Android SDK.

```
./gradlew :core:test :app:assembleDebug
```

## Releases

Every merge to `main` publishes a signed APK as a GitHub Release, and installed apps update from
it. Setup (signing key and secrets) is in [docs/RELEASING.md](docs/RELEASING.md).
