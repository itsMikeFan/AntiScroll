# Golden screen dumps

Each file is a screen dump saved by the app's Inspector (Diagnostics > Inspector), placed in
`golden/<package>/` and named `<EXPECTED_SCREEN>__<what>.json`. `./gradlew :core:test` checks that
every dump still classifies as its expected screen, so a rules change can't silently break one.

Files named `*__device-ig<versionCode>*.json` (Instagram) or `*__device-tt<versionCode>*.json` (TikTok) are real dumps from a phone. This repo is public, so run every
real dump through `tools/redact_dump.py` first: it keeps IDs, classes, bounds and state, and drops every content
description or label text that isn't a generic Instagram or TikTok label (usernames, captions, message previews).

Files whose name contains `synthetic` were written by hand to exercise cases no real dump covers yet.

Screens that depend on where the user came from (a reel swiped to after a friend's DM reel) are
kept in `rules/sequences/` and tested as sequences in `ClassifierTest`, not as single dumps here.
