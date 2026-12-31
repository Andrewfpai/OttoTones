# OttoHSK Tones (Android)

Fix fossilised Mandarin tones: say a word, see your pitch drawn over the
tone's target shape, and get told which tone it actually sounded like.
A Kotlin port of the Tones page in OttoHSK. Works offline; everything stays
on the phone.

## Tabs

| Tab | What it does |
| --- | --- |
| Practice | The 20 tone-pair model words (飞机 1-1 … 谢谢 4-neutral), the 16 single tones (mā má mǎ mà …), and your weak words. Listen, record, see the score per syllable, play your voice back. |
| Hearing | The phone says a word; you pick its tones. Below 90% means train the ear first. |
| Test | All 20 pair words, once each, no model voice. Take it weekly: under 60% fossilised · 60–80% improving · 80–90% good · 90%+ solid. |
| Progress | Tones right per day, per-tone accuracy and what each tone sounds like when it's wrong, the pair grid, test history, weak words. |
| Voice | Your high and low (scoring uses your own range), the Mandarin voice and its speed, clearing progress. |

## How scoring works

- Pitch: YIN on 16 kHz audio, 10 ms steps, octave slips repaired.
- Syllables: voiced stretches, merged or split (at the quietest point) to match the word's syllable count.
- Each syllable's pitch is mapped onto the 1–5 Chao scale using your calibrated range, then compared with the five tone shapes (1, 2, half 3, full 3, 4). Nearest shape = the tone it sounded like; distance to the target shape = the 0–100 score.
- Tone sandhi is applied first (你好 is scored as ní hǎo), and neutral tones aren't scored.

The analysis code (`core/`) is plain Kotlin with JVM unit tests on synthetic voices: every tone pair, two voice ranges, five variations.

## Build

Needs the Android SDK at `D:\Android\Sdk` (see `local.properties`) and JDK 17.

```
set JAVA_HOME=D:\Android\jdk17
gradlew testDebugUnitTest      # unit tests
gradlew assembleRelease        # signed APK in app/build/outputs/apk/release/
```

`versionCode` is the git commit count, so each committed build installs over the last.

## Signing key

`keystore/` holds the release key and its password (git-ignored). **Back that
folder up.** Without the exact same key, a new version can't install over the
old one, and the only way forward is uninstalling, which deletes your progress.

## Debug builds

A debug build reads `files/fake.raw` (16 kHz mono float32) instead of the
microphone while that file exists, for testing on an emulator. Release builds
don't have this.
