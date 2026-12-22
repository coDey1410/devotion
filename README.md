# Devotion

Android app: read a full Bible chapter, bank minutes, spend them on the apps you choose to lock.
Offline, except for the optional chatbot.
Design and package structure: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). Product spec: [docs/PRODUCT_SPEC.md](docs/PRODUCT_SPEC.md).

## Build
Needs JDK 17 and Android SDK platform 36 (path in `local.properties`).

    export JAVA_HOME=~/Library/Java/JavaVirtualMachines/jdk-17.0.21.1+2/Contents/Home
    ./gradlew assembleDebug testDebugUnitTest

The tests include `ScreensTest`, which opens the real app on a simulated phone and leaves a picture of each screen in
`app/build/screens`. Its first run downloads Robolectric (about 370 MB, into `~/.gradle` and `~/.m2`).

Install on a phone with USB debugging on:

    ~/Library/Android/sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk

## Look
Colours, type and shapes are in `ui/theme/Theme.kt`, all built from five palette colours; shared parts and motion are in
`ui/theme/Components.kt`. The Outfit font is used under the SIL Open Font License (`docs/licenses/Outfit-OFL.txt`).

## Spotlight tour
The first visit to Today and to a chapter each start a short tour that lights up one thing at a time (`ui/tour`). Settings > About
shows it again. To add a stop, add it to `TourStop` and put `Modifier.tourTarget(...)` on the thing it points at.

## Bible text
Berean Standard Bible (public domain), from bible.helloao.org. Rebuild and check the bundled database with:

    python3 tools/build_bible_db.py
    python3 tools/test_build_bible_db.py

## Ezra, the chatbot
Long-press text in a chapter for Copy, Ask Ezra, Read aloud, and Highlight or note, or tap E in the header to ask about the whole
chapter. Ezra explains in context and answers only questions about the Bible. It uses the Gemini API (`gemini-3.5-flash-lite`) and needs a key from
[Google AI Studio](https://aistudio.google.com/api-keys): Settings > Ask Ezra in the app
has a guide and the field for it. The key is saved only after Google has accepted it, and everything that opens Ezra stays off
until then, or again if Google later rejects the key. Never put a key in this project.

Name and instructions are in `explain/ExplainPrompt.kt`; model and request are in `explain/GeminiExplainer.kt`.

**Before giving the app to other people**, check Google's [terms](https://aistudio.google.com/docs/terms) (read December 2026):
* Do not ship your key inside the app, where anyone can extract it. Put a small server that holds the key in between, and point
  `GeminiExplainer.MODEL_URL` at it.
* Apps that use the API must not be directed at, or likely to be used by, people under 18.
* Users in the EEA, Switzerland and the UK may only be served with a paid key. With a free key, Google may use questions to
  improve its products, and people may review them.

## Check on a real phone (not yet done)
1. App opens, and a chapter displays: the first real test of Room opening `bible.db`.
2. Onboarding shows your real 7-day totals; compare with Digital Wellbeing.
3. Shield appears within about 2 s of opening a locked app, covers the whole screen, and Back goes home.
4. "Read to unlock" and "Leave app" work from the shield (especially Android 15 and 16).
5. Finish a chapter: minutes are credited, spent in the locked app, and the shield returns at zero.
6. 3-minute peek ends on time, and the daily limit holds.
7. An incoming call while shielded can be answered; a call inside a locked app is not covered.
8. Screen off/on, reboot and app update: locking continues.
9. Turning off usage or overlay access: the app says locking is off.
10. Widget, note export, TalkBack, large text, AMOLED theme.
11. Read aloud: the voice starts, pauses, skips about 10 s each way, changes speed, and follows the text; it pauses for a
    call, unplugged headphones and leaving the app, and keeps going when the phone is rotated.
12. Text selection: long-press, drag both handles across lines, and use every menu item; the menu follows scrolling; a tap clears
    the selection without opening a verse; pasting still works in the takeaway field.
13. Ezra: E and "Ask Ezra" are off without a key; add a wrong key, then a right one; ask about a word, a line and a sentence; ask something off-topic; try it in airplane mode.
14. Spotlight tour: after onboarding and in the first chapter; Next, Skip, Back, and TalkBack.
15. Overnight battery use, and survival on Samsung, Xiaomi, OnePlus and Vivo.

## Known gaps
Split screen tracks only the most recently used app; picture-in-picture is not detected; audio from a covered app may continue.
Not in v1.0: cross-references (table exists, empty), commentary, listening with the screen off, mood passages, Quick Settings tile, Reels/Shorts blocking,
strict mode, reading rings, purchases, translations of the interface.
