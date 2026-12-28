# Crux

An offline Android app for practising system design interviews. You start with a vague goal, ask questions, and build a design that follows from the answers. Then something changes, and you decide what has to be redone.

<p>
<img src="docs/guided-ask.png" width="19%" alt="Choosing which questions to ask the interviewer">
<img src="docs/guided-decide.png" width="19%" alt="A wrong choice shows what goes wrong">
<img src="docs/guided-change.png" width="19%" alt="Marking which decisions a new fact breaks">
<img src="docs/build.png" width="19%" alt="Drawing a design in stages">
<img src="docs/one-pager.png" width="19%" alt="The one-page reference design">
</p>

## What's in it

- **40 problems**, from URL shorteners and news feeds to build caches, CI systems and GPU schedulers.
- **Four steps for each**, with less help every time:
  1. **Guided:** a vague goal, your questions, a design, then changes.
  2. **From memory:** the same path, but nothing is listed for you.
  3. **Build:** draw it in stages, with checkpoints to roll back to. Kill a box to see what breaks.
  4. **Mock:** 45 minutes on paper, then compare with a one-page reference design.
- **Firehose:** about 1,700 short cards, mixed and repeated so that the ones you miss come back.
- **Private:** no account, ads or tracking. The app doesn't even ask for network access.

The content was written with the help of AI, and no expert has reviewed it. If you disagree with something, you may well be right: open an issue or send a pull request.

## Install

Download the APK from [Releases](../../releases) and open it on a phone with Android 10 or later.

There's no iPhone version yet. If you'd like to make one, start with [PORTING.md](PORTING.md).

## Build it yourself

You need JDK 21 and the Android SDK. Set `JAVA_HOME` and `ANDROID_HOME`, then:

    ./build.sh      # builds crux.apk
    ./test.sh       # runs the tests, which also check all of the content

The APK is signed with your own Android debug key, so it won't install over one that was built on another computer. Back up your progress in the app first (Progress, then Back up).

## How it's organized

| Where | What |
|---|---|
| `content/` | All problems, walkthroughs, one-pagers and cards, as plain text. [FORMAT.md](content/FORMAT.md) explains it |
| `core/` | The logic in plain Kotlin: parser, spaced repetition, design checks. No Android code |
| `app/` | The screens, in Jetpack Compose |
| `tools/guess_test.py` | Checks whether the wording of a card gives its answer away |

## Add or fix a problem

You only need to edit text files. Run `./test.sh` afterwards. It fails if, for example:

- a decision has no question that settles it
- a reference design has a single point of failure
- the right option is the longest one too often

Then run `python3 tools/guess_test.py`. It plays the cards without knowing anything about system design, and prints how often it's right next to what luck alone would give. The closer the two are, the better.

## License

[MIT](LICENSE)
