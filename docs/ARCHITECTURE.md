# Architecture

Kotlin, Compose, Material 3, Room, DataStore. One Gradle module, manual DI (`AppContainer`). Only `explain/` uses the network.
Contracts live in `domain/`; UI and services depend on those interfaces, never on DAOs.

```
com.bibletounlock.app
├── BibleApp, MainActivity, AppContainer   app entry, dependency container
├── domain/        Models.kt, Contracts.kt  plain Kotlin types and interfaces
├── data/
│   ├── bible/     read-only bible.db: entities, DAO, database
│   ├── user/      user.db: rules, ledger, peeks, progress, annotations
│   └── repo/      implementations of the domain repositories
├── lock/          minute bank, usage polling, lock decisions, foreground service, shield overlay
├── reading/       anti-skim rules, pagination, verification questions (pure Kotlin)
├── explain/       chatbot: instructions, Gemini API client, encrypted key storage
├── speech/        read aloud: chapter script, play/skip/speed logic, Android text-to-speech
├── ui/
│   ├── theme/  nav/  tour/ (spotlight tour)
│   ├── reader/  library/  notes/
│   └── onboarding/  home/  apps/  settings/  checklist/
└── widget/        Glance home-screen widget
tools/             build_bible_db.py, converts the BSB JSON to assets/bible.db
```

## Two databases
`bible.db` ships in assets and can be replaced wholesale by an app update. `user.db` holds everything personal
and must never use destructive migration.

## Minute bank
* Append-only ledger; balance = `SUM(delta_seconds)`, never negative, capped (default 60 min).
* Reward scales with length: 5 seconds banked per second of reading at 200 wpm, limited to `rewardMinutes` (default 15) per
  chapter, minimum 60 s. So about 3 reading minutes earn 15, and Psalm 117 does not.
* A chapter is credited once per local day (`source_key` is unique).
* Only foreground time in a locked app, with the screen on, is charged. Peek time is not charged.

## Lock decision, in order
not locked app → ALLOW; locking off → ALLOW; active peek for this app → ALLOW; QUIET window → SHIELD;
FREE window → ALLOW (uncharged); balance > 0 → ALLOW + charge; otherwise SHIELD.
If QUIET and FREE overlap, QUIET wins.

## Read aloud
Uses the phone's text-to-speech, preferring an offline voice. Engines cannot seek, so pause remembers the word and a
10-second skip restarts at a word that distance away, judged by the voice's measured pace. Listening counts as active
reading and marks sections as read, but the minimum time below still applies.

## Selecting text and asking the chatbot
Compose exposes selected text only through Copy, so `SelectionMenu` presses the built-in Copy, intercepts the clipboard, and
`PassageFinder` locates the string in the chapter again (screen position settles repeated words). `PassageFinder.display` must
match the characters drawn by `scriptureText`; a test checks this.
A question sends the instructions, the open chapter, the marked text and the conversation. No SDK, because one streamed
request is all that is needed.
The API key is encrypted with the Android Keystore and excluded from backups. Conversations are kept in memory only.

## Anti-skim
Minimum active time = words / 400 wpm (a generous fast reader), only counted while the reader is resumed and
the screen is touched or advanced at least every 2 minutes. All pages must be visited. Then one light check of the
reader's choice: key phrase, one-question recap, or a 5-word takeaway.
