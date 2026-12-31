# OttoHSK Tones (Android)

Fix fossilised Mandarin tones: say a word, see your pitch drawn over the
tone's target shape, and get told which tone it actually sounded like.
Also drills look-alike sounds (shu/su, zhi/zi, shi/she), and lets you talk
freely and see what a listener would have understood. Everything stays on
the phone; only Free talk with the phone's own recogniser may use the internet.

## Tabs

| Tab | What it does |
| --- | --- |
| Tones | Practice: the 20 tone-pair model words (飞机 1-1 … 谢谢 4-neutral), the 16 single tones (mā má mǎ mà …), and your weak words. Listen, record, see the score per syllable, play your voice back. Test: all 20 pair words, once each, no model voice. Take it weekly: under 60% fossilised · 60–80% improving · 80–90% good · 90%+ solid. |
| Sounds | Sound pairs: s·sh, z·zh, c·ch and -i·-e (shi/she). Pick the sounds, then a level: 1 one syllable (书 vs 苏), 2 words (诗人 vs 私人), 3 a pair in one go (诗人私人), 4 phrases and tongue twisters (四是四，十是十). Each tricky syllable is judged on its own. After 12 of 15 right, it offers the next level. |
| Hearing | The phone says a word; you pick its tones. About 270 words, from one syllable to four-character phrases, filterable by length. Below 90% means train the ear first. |
| Talk | Free talk: speak about anything (there are topic prompts) and it writes down what it understood, with pinyin and a ▶ to hear it said properly. Uses the phone's recogniser (usually Google's, most accurate) or the built-in offline one. |
| Progress | Tones right per day, per-tone accuracy and what each tone sounds like when it's wrong, sound-pair accuracy, the pair grid, test history, weak words. "Voice & settings" opens your high and low (tone scoring uses your own range), the Mandarin voice and its speed, and clearing progress. |

## How scoring works

- Pitch: YIN on 16 kHz audio, 10 ms steps, octave slips repaired.
- Syllables: voiced stretches, merged or split (at the quietest point) to match the word's syllable count.
- Each syllable's pitch is mapped onto the 1–5 Chao scale using your calibrated range, then compared with the five tone shapes (1, 2, half 3, full 3, 4). Nearest shape = the tone it sounded like; distance to the target shape = the 0–100 score.
- Tone sandhi is applied first (你好 is scored as ní hǎo), and neutral tones aren't scored.

## How sound pairs are judged

An offline recogniser ([Vosk](https://alphacephei.com/vosk/), small Chinese
model) is given a short list instead of free choice: the item as written, and
the item with one syllable swapped for its look-alike (书 vs 苏, or for 是 both
四 and 社). Whichever it finds closer is what you said. Each tricky syllable
gets its own comparison, so a mistake is pinned to one syllable. Look-alikes
always keep the same tone, so tone never decides. An unclear answer is shown as
"?" and isn't counted against you.

`core/Sounds.kt` holds the items and the stand-in characters. When changing
them, run the unit tests (they write `app/build/sound-checks.json`, every
question the recogniser will be asked) and check them against the real model.

The model (about 42 MB) is too big for git. The build downloads it once into
`models/` (git-ignored), checks its SHA-256, and adds it to the assets. It comes
from this repo's `model-vosk-small-cn-0.22` pre-release, a copy of the official
file from alphacephei.com (Apache 2.0), mirrored because that site isn't
reachable from every network. Ottostore ignores pre-releases.

## How tones are scored (details)

The analysis code (`core/`) is plain Kotlin with JVM unit tests on synthetic voices: every tone pair, two voice ranges, five variations.

## Build

Needs the Android SDK at `D:\Android\Sdk` (see `local.properties`) and JDK 17.

```
set JAVA_HOME=D:\Android\jdk17
gradlew testDebugUnitTest      # unit tests
gradlew assembleRelease        # signed APK in app/build/outputs/apk/release/
```

`versionCode` is the git commit count, so each committed build installs over the last.

## Releases and Ottostore

Every push to `main` builds a signed release on GitHub Actions and publishes it
as release `v<versionName>` with `OttoHSKTones-<versionName>.apk` and
`app.json`, the format Ottostore reads. Ottostore lists it as "OttoHSK Tones"
and installs updates over the old version.

The workflow needs two repository secrets (Settings > Secrets and variables > Actions):

- `TONES_KEYSTORE_BASE64`: the contents of `keystore/ottohsk-tones.jks.base64.txt`
- `TONES_KEYSTORE_PASSWORD`: the `storePassword` in `keystore/keystore.properties`

Optional: `FCM_SERVICE_ACCOUNT` (the same Firebase service account the other apps use), so
phones hear about a new version within seconds instead of at the 12-hour check.

## Signing key

`keystore/` holds the release key and its password (git-ignored). **Back that
folder up.** Without the exact same key, a new version can't install over the
old one, and the only way forward is uninstalling, which deletes your progress.

## Debug builds

A debug build reads `files/fake.raw` (16 kHz mono float32) instead of the
microphone while that file exists, for testing on an emulator (Tones, Sounds
and offline Talk). Release builds
don't have this.
