# Making an iPhone version

Most of the work in Crux is the content, and that's plain text you can use as it is. What you need to write is the screens and, depending on the route you pick, the logic behind them.

| Part | Size | On iPhone |
|---|---|---|
| `content/*.txt` | 500 KB | Use it unchanged |
| `core/` | about 800 lines of Kotlin | Share it or rewrite it, see below |
| `app/` | about 1,300 lines of Compose | Rewrite it |

You need a Mac with Xcode. With a free Apple ID, an app you install on your own phone stops working after 7 days and has to be installed again.

## Two ways to do it

**Rewrite the logic in Swift.** It's small, has no dependencies, and `CoreTest.kt` tells you what it has to do. This is the simplest setup if you don't know Kotlin.

**Share the logic with Kotlin Multiplatform**, and write the screens in SwiftUI. `core/` has no Android code, but it does use a few functions that only exist in Java. You'd have to replace these first:

- `Integer.toHexString` in `Parser.kt` and `Walkthrough.kt`
- `toSortedMap` in `Parser.kt` and `Layout.kt`
- `sortedSetOf` in `Progress.kt`
- `"%,d".format` in `Numbers.kt`

Nobody has tried this yet, so expect a surprise or two.

## What each file does

A good order to work in, since each step gives you something that runs:

1. `Model.kt` and `Parser.kt` turn the text files into problems and cards. Port the tests along with them, because they catch mistakes in the content too.
2. `Walkthrough.kt` is the guided walkthrough, and makes the review cards from it. Its screen is `Stages.kt`.
3. `Progress.kt` decides when a card comes back, and `Feed` picks the next one. The screen is `Drills.kt`.
4. `Numbers.kt` makes endless estimation questions.
5. `Graph.kt` checks a drawn design. The canvas is `Build.kt`.
6. `Layout.kt` arranges the reference designs, which are shown by `Reference.kt`.

`Mock.kt` and `Home.kt` are only screens. `AppModel.kt` saves everything.

## Easy to miss

- **Shuffle the options** every time a card is shown. In the files, the right one often comes first. Two exceptions: keep the order if `fixedOrder` is set, and keep an option marked `last` ("Nothing") at the bottom.
- **Don't mark questions as right or wrong** in the guided walkthrough. If you didn't ask for something, it's simply missing from your notes when you need it.
- **A wrong choice shows what happens**, and then you choose again.
- **Easy cards retire.** Once you pass a card, its from-memory version (`after`) takes its place.
- **Confident mistakes come back first**, after 3 minutes instead of 10.
- **Progress is a log.** Every answer is one line, and everything else is worked out from it at start. That way the rules can change without anyone losing their history.

If you want backups to work on both Android and iPhone, keep the same line format and card IDs. A line has six fields separated by tabs: time in milliseconds, card ID, skill, concepts separated by commas, score from 0 to 1, and confidence. Some IDs end in a hash of the text. It's Java's `String.hashCode()` in hexadecimal: `h = 31 * h + c` over UTF-16 units, in 32 bits.

## Sending changes back

Fixes to `content/` help both versions, so please send those as pull requests here. The iPhone app can live in your fork, or in an `ios/` folder in this repo.
