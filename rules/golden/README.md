# Golden screen dumps

Each file is a screen dump saved by the app's Inspector (Diagnostics > Inspector), placed in
`golden/<package>/` and named `<EXPECTED_SCREEN>__<what>.json`. `./gradlew :core:test` checks that
every dump still classifies as its expected screen, so a rules change can't silently break one.

Files whose name contains `synthetic` were written by hand to exercise the engine before real dumps existed.
Replace them with real dumps from a device as soon as you have them.

Reel viewers (`REEL_VIEWER_*`) depend on where the user came from, so they are tested as
sequences in `ClassifierTest`, not as single dumps here.
