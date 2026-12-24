# Crux

Offline Android app for practising system design interviews. No internet permission, ads or telemetry.

- `./build.sh` builds `crux.apk`. Install with `~/Android/Sdk/platform-tools/adb install -r crux.apk`, or copy it to the phone.
  It's signed with this machine's `~/.android/debug.keystore`; keep that file, or updates won't install over the old app.
- `./test.sh` runs the unit tests, which also validate the whole bank.
- `tools/guess_test.py` checks whether wording alone gives answers away. Run it after editing cards.
- `content/*.txt` is the bank and `content/FORMAT.md` describes it. Adding problems needs no code changes.
- `content/pages*.txt` holds the one-page reference designs. Tests check that each passes its own builder stages, has no single point
  of failure, and draws without arrows running behind boxes.
- `content/walks.txt` holds the staged walkthroughs (a trial, ride sharing only). The parser rejects a decision that no question settles.
- `core/` is plain Kotlin (parser, scheduling, graph review). `app/` is the Compose UI.

Progress is an append-only log replayed at start, so scheduling rules can change without losing history.
