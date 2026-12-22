# Project Prompt: Next-Gen Android Bible-to-Unlock App

Act as a Senior Android Engineer (Kotlin, Jetpack Compose, Room, Material 3) and Product Architect. Design and build an offline-first Android app that blocks distracting social media apps and unlocks them through real, unabridged Bible reading—built to outperform existing iOS-first competitors like BibleScroll on retention, trust, comprehension depth, and Android-native capabilities.

---

## 1. Core Positioning & Anti-Patterns to Avoid

* **No fake onboarding gimmicks:** Do NOT use a "97% calculating..." fake spinner, inflated "8 years of your life" fear claims, forced binary gender selectors, or aggressive "entire Bible in 21 days" promises.
* **No all-or-nothing morning loophole:** Once unlocked, apps must NOT stay unlocked for the entire rest of the day after one quick skim.
* **No paywalling public-domain basics:** Core offline Bible reading, 1–2 locked apps, daily verse, basic streaks, and a home widget must be free.
* **Full, unabridged scripture only:** Never show short AI summaries in place of real Bible passages. Render rich, properly formatted chapters with headings, paragraph breaks, poetry indentation, and footnotes.

---

## 2. Feature Specification

### A. Real-Data Onboarding

* Request `UsageStatsManager` permission early in onboarding.
* Display the user's **actual** last 7 days of screen time for Instagram, YouTube, gaming, or other selected distracting apps.
* Ask two functional questions that actually alter the app:
  1. **Familiarity level** (*Just starting out, Know the basics, Fairly familiar, Know it well*) → controls the default depth of tap-to-explain verse context cards.
  2. **Daily time budget** (*5 min, 10 min, 15 min, 20+ min*) → generates realistic reading plan milestones (e.g., Gospel of Mark in 10–14 days, 30-day Proverbs habit).

### B. Smarter Locking Mechanics (The Minute-Bank Engine)

* **Minute-Bank Economy:** Replace full-day unlocks with time banking.
  * Example default: Reading 1 full chapter (or 3 verified reading minutes) banks **15 minutes** of distracting-app usage.
  * When the bank hits `0`, the lock shield politely returns.
  * Support separate schedules for morning quiet time vs. late-night doomscroll windows.
* **Light Anti-Skim Verification:** Prevent rapid scrolling straight to the bottom via unobtrusive checks:
  * Natural minimum reading timer based on chapter word count.
  * Choice of one lightweight verification: tap a highlighted key phrase, answer a single 1-question recap, or jot a 5-word takeaway.
* **Conscious Pause + "SOS Utility Peek":**
  * When opening a locked app out of habit, show a 3–5 second breathing pause and the real pickup count (*"Opened Instagram 11 times today"*).
  * Provide a capped **3-minute Utility Peek** (limited tokens per day) for urgent work/college messages so users don't force-disable or uninstall the app.
* **Mood- and Moment-Matched Passages:**
  * Alongside the user's sequential reading plan, let them tap a quick intent on the lock screen (*Stressed, Distracted, Grateful, Need Focus*) to pull a relevant full passage immediately.

### C. Rich Unabridged Bible Reader & Comprehension Depth

* **Reader UI:** Clean, calm, distraction-free Material You / AMOLED-friendly monochrome theme with no social feeds. Paginate by full chapter or section (200–1,000 words per screen).
* **Adaptive Depth on Tap (No Clutter):**
  * **Beginners:** Tapping a verse opens a crisp bottom sheet with a 2-line plain-language context card (*Who's talking, what's happening, why it matters*).
  * **Experienced readers:** Toggle cross-references, chapter outlines, public-domain commentary excerpts, or original Greek/Hebrew interlinear word notes.
* **Audio Unlock Mode:** Optional hands-free narration (Android TTS or cached public-domain audio) so commuters can earn minutes by listening.
* **Own-Your-Data Highlights & Reflection Log:** Subtle highlight colors, short personal notes tied to the passage that unlocked their phone, and 1-tap local export to Markdown/TXT.

### D. Accountability Without Toxic Social Feeds

* **"Keyholder" Strict Mode (Optional):** Turning off blocking or raising daily limits requires either a 15-minute cooldown timer, typing a short pledge, or approval from one trusted friend/spouse/mentor via a simple code/link.
* **Micro-Group Reading Rings (v1.5/v2):** Allow 2–10 friends or a small group to share one reading plan with minimal presence dots (*"3 of 5 finished today"*). Zero comments, likes, or algorithmic feeds.

### E. Ethical Freemium & Localization

* **Free Tier:** Full offline reading (public-domain translations), 1–2 locked apps, daily verse, basic streaks, and home-screen widget.
* **Pro / One-Time Supporter Tier:** Unlimited app rules, Reels/Shorts-only blocking, minute-bank tuning, deeper study/commentary packs, and group sync.
* **Localization Wedge:** Full Unicode support ready for English (BSB, WEB, KJV, ASV) plus high-growth Android languages (Hindi, Bengali, Tamil, Malayalam, Telugu, Spanish, Portuguese, Tagalog, Indonesian, Swahili).

---

## 3. Android-Specific Technical Requirements

* **Architecture:** Kotlin, Jetpack Compose, Material 3 (dynamic colors + true black AMOLED mode), MVVM/MVI, Coroutines/Flow, Hilt (optional), and Room (SQLite).
* **Offline-First Bible Database:**
  * Bundle a pre-populated `bible.db` in `app/src/main/assets/` loaded via `Room.databaseBuilder(...).createFromAsset("bible.db")`.
  * Primary text source: **Berean Standard Bible (BSB)** (public domain) using structured JSON/USJ/USFM formatting (via `berean.bible` or AO Lab's Free Use Bible API `bible.helloao.org`) to preserve section headings, paragraph breaks, poetry indentation, and footnotes.
  * Layer in **OpenBible.info** cross-references (\~340,000 entries from *Treasury of Scripture Knowledge*) and public-domain commentaries (e.g., *Matthew Henry*, *Adam Clarke*, *Jamieson-Fausset-Brown*) on demand or via cached JSON.
  * Track reading state in a local `read_progress` table (`book_id`, `chapter`, `last_read_verse`, `word_count`, `timestamp`).
  * **License Guardrail:** Do NOT bundle copyrighted translations (NIV, ESV, NLT, RVR1960). Stick strictly to public-domain or explicitly permissive commercial-use datasets.
* **App Locking & Sub-App Blocking:**
  * **MVP (v1):** Use `UsageStatsManager` + `SYSTEM_ALERT_WINDOW` overlay (or foreground service with reliable notification) to detect locked app launches and enforce the minute bank.
  * **v1.5+ Upgrade:** Optional `AccessibilityService` module to detect and block *only* addictive sub-feeds (Instagram Reels, YouTube Shorts, Explore) while allowing DMs and regular videos—include clear in-app disclosure and Play Store compliance justification.
* **System-Level Ergonomics:**
  * Quick Settings `TileService` (*"Lock Socials for 1h"*).
  * Interactive Home-Screen Widget (Glance / AppWidget) showing Daily Verse, Streak, and current Minute-Bank balance.
* **OEM Battery-Kill Guardrails:**
  * Build a calm, visual 1-step setup checklist guiding users on Samsung, Xiaomi, OnePlus, and Vivo devices to enable battery exemption and autostart so background locking never gets killed.

---

## 4. Suggested MVP Roadmap

1. **v1.0 (Core Loop):** Real `UsageStatsManager` onboarding + Offline BSB Room reader (full formatted chapters) + Minute-Bank locker + Conscious Pause & SOS Utility Peek + Lightweight anti-skim check + Basic highlights/notes + OEM reliability checklist + Home widget.
2. **v1.5 (Depth & Audio):** Tap-to-view cross-references & public-domain commentaries + TTS/audio unlock + Mood-matched passages + Quick Settings tile + Markdown export.
3. **v2.0 (Retention & Expansion):** `AccessibilityService` Reels/Shorts-only blocking + Keyholder Strict Mode + Micro-Group Reading Rings + Additional regional languages.

---

## 5. First Deliverable Request

Start by generating:

1. The **Room database schema** (`@Entity` and `@Dao` classes) covering formatted Bible chapters/blocks, cross-references, highlights/notes, locked app rules, minute-bank ledger, and reading progress.
2. A **clean project package structure** for the Android app.
3. The **Minute-Bank Manager & UsageStats polling logic** with battery-friendly safeguards.