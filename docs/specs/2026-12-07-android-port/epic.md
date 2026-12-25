# Epic: KeeForge for Android (working title)

> Status: **agreed** in the grilling session of 2026-12-07. Milestone `read-and-fill` is implemented on its branch and waits for checks on a phone ([handover](../../handover.md)). Changed since: the KDBX core ([ADR 0001](../../adr/0001-android-kdbx-core-in-kotlin.md)) and the clipboard and reveal rules ([ADR 0002](../../adr/0002-android-follows-ios-behaviour.md)).

## Problem Statement

I use KeeForge on my Mac and my iPhone and like how it works and looks: calm, uncluttered, quick to the password I need. My personal phone runs Android, and there is no KeeForge for it. The Android KeePass apps that exist open the same database, but they don't feel like KeeForge, and a straight copy of the iPhone app would feel wrong on Android. My database lives on Google Drive and must stay usable from all three devices without risk of damage.

## Solution

A native Android app, built in an `android/` folder of this fork, that answers the question: *what would KeeForge look and feel like if it had been designed for Android from the start?*

- It uses KeeForge's words, colours, typography and behaviour, expressed with Android's own components, navigation and conventions (Jetpack Compose, Material 3 Expressive).
- It opens the existing database through Android's system file picker, so Google Drive, OneDrive and any other storage app on the phone can supply the file.
- The first milestone is read-only: unlock, browse, search, copy, verification codes, biometric unlock, auto-lock and Android Autofill. Editing and safe saving follow in the second milestone; the third prepares the public Google Play release.
- It is published under its own name. The KeeForge maintainers are asked separately whether they want an official Android edition.

## Clarified requirements

| # | Question | Decision |
|---|---|---|
| Q1 | Personal app or published? | Published on Google Play. The owner has a personal Play developer account. |
| Q2 | Where does the database live? | Google Drive today; OneDrive and WebDAV must also work. |
| Q3 | First milestone? | Read-only. Editing and saving in milestone 2. |
| Q4 | Look? | Google's current design language, Material 3 Expressive, with Jetpack Compose. |
| Q5 | Where does the code live? | Own folder `android/` in this fork, next to the untouched iOS sources. |
| Q6 | Spec and tickets? | Spec in `docs/specs/`, tickets as GitHub Issues on the fork with GitHub milestones. Branches `dev` and `milestone/<slug>`. |
| Q7 | Wording? | KeeForge's own terms (`docs/i18n/glossary.md`), Android's names for platform features. It must feel like a KeeForge app. |
| Q8 | Reuse the Swift core? | Try KeeForge's Swift packages on Android first (spike), then decide. |
| Q9 | Name and brand? | Own name and icon before any Play publication. Ask the maintainers about an official edition in parallel. |
| Q10 | Play account? | Personal; creation date unknown. If Play requires the closed test (12 testers, 14 days), it is part of milestone 3. |
| Q11 | Cloud access? | System file picker only for now. A built-in Google Drive client (own download and upload) is wanted later. |
| Q12 | Minimum Android version? | Android 12 (API 31). Phones first, layouts adapt to foldables and tablets. |
| Q13 | Languages? | As KeeForge: all nine shipped locales. |
| Q14 | Milestones? | `read-and-fill`, `edit-and-save`, `play-release`. |
| Q15 | Order of work? | Spec first, then the ticket plan; development test-first along agreed seams. Implementation starts later. |
| Q16 | Does Autofill use the app's unlocked database? | Yes. When the database is locked, Autofill unlocks it itself with the biometric prompt; the same lock rules end both. |
| Q17 | Suggestions before unlocking? | Yes, like KeeForge's "Quick AutoFill": a small suggestion index outside the encrypted database holds only site, username or title, and entry ID. Passwords stay only in the encrypted database and are read after unlock. Switchable per database. |
| T1 | Test strategy? | Fast tests first, on every push to a milestone branch and on its pull request into `dev`; slow tests never run there. The emulator suite is built last and runs only toward `main`, on release tags and daily. |

## Milestones

1. **`read-and-fill`**: the core spike (first ticket), then opening and unlocking, browsing, search, entry detail, copy, verification codes, biometric unlock, auto-lock, screen protection and Android Autofill. Delivered to the owner's phone through Play's internal testing track.
2. **`edit-and-save`**: create, edit, move and delete entries and groups; save with KeeForge's save-safety rules; conflict handling when the file changed elsewhere.
3. **`play-release`**: emulator test suite; store listing in all nine languages; privacy policy and Play's data safety form; closed test if required; production release.

Later, each as its own milestone when planned: attachments, passkeys, database creation, hardware keys (YubiKey), built-in Google Drive client, built-in OneDrive and WebDAV clients, favicons.

## User Stories

Actors: **user** (someone with a KeePass database who uses the Android app), **KeeForge user** (also uses KeeForge on iPhone or Mac with the same database), **maintainer** (develops and releases the Android app). Milestone in brackets.

### Opening a database

1. As a KeeForge user, I want to add my database from Google Drive through Android's file picker, so that I can use the file my Mac and iPhone already use. [M1]
2. As a user, I want to add a database from OneDrive or any other storage app that appears in the file picker, so that I am not tied to one provider. [M1]
3. As a user with a WebDAV or Nextcloud server, I want to open my database through a storage app such as Nextcloud or DAVx⁵ in the file picker, so that I can use WebDAV before a built-in client exists. [M1]
4. As a user, I want the app to keep access to the database after a restart without picking it again, so that opening it is one tap. [M1]
5. As a user, I want to keep several databases in a "Databases" list, each with its name, file and source, so that I can switch between work and personal databases. [M1]
6. As a user, I want to rename a database in the list and remove it, so that the list stays tidy; removing it also deletes its cached copy and saved biometric key. [M1]
7. As a user, I want to be told when the file I picked is not a KeePass database, so that I don't wonder why nothing opens. [M1]
8. As a user, I want to be told when I add the same database twice, so that the list has no duplicates. [M1]
9. As a user, I want one database marked "Quick Launch" to open directly when I start the app, so that I reach my main database fastest. [M1]
10. As a user, I want the app to keep an encrypted copy of my database on the phone, so that I can read it offline and Autofill works without network. [M1]
11. As a user, I want to see when the copy I am looking at may be older than the file in the cloud, so that I know when I might miss a recent change. [M1]

### Unlocking

12. As a user, I want to unlock with my master password, so that my database opens as it does on my other devices. [M1]
13. As a user, I want to unlock with a key file, alone or together with my password, and have the app remember the key file per database, so that I don't pick it every time. [M1]
14. As a user, I want KDBX 4.x databases and older KDBX 3.1 databases to open, whichever cipher (AES-256, ChaCha20, Twofish) and key derivation (AES-KDF, Argon2d, Argon2id) they use, so that any KeePass database works. [M1]
15. As a user, I want a clear "Couldn't Unlock Database" message when the password or key file is wrong, so that I know to try again rather than suspect a broken file. [M1]
16. As a user, I want repeated wrong attempts to slow down, so that someone holding my phone cannot guess quickly. [M1]
17. As a user, I want distinct, actionable messages for a damaged file, an unsupported format, a file that moved or lost permission, and key derivation settings too demanding for the phone, so that I know what to do next. [M1]
18. As a user, I want to copy error details from a failure screen, so that I can report a problem without exposing my data. [M1]
19. As a user, I want unlocking to stay responsive while the key is derived, so that the app never looks frozen. [M1]

### Biometric unlock

20. As a user, I want to unlock with my fingerprint or face after I have once unlocked with my password, so that daily use is quick. [M1]
21. As a user, I want the saved biometric key to stop working when fingerprints or faces on the phone change, so that someone who adds their own fingerprint cannot open my database. [M1]
22. As a user, I want the app to store only the derived key, never my master password, so that a leak of the phone's key store cannot reveal my password. [M1]
23. As a user, I want a "Require Master Password" setting (Always, Every 14 Days, Every 30 Days, Never), so that I keep practising my password. [M1]
24. As a user, I want an "Auto-Unlock" option that shows the biometric prompt as soon as a database opens, so that I don't have to tap first. [M1]

### Locking and privacy

25. As a user, I want the database to lock when the app goes to the background, so that nobody can read it after I switch apps. [M1]
26. As a user, I want an auto-lock timeout (Immediately, 30 Seconds, 1 Minute, 5 Minutes, Never) that counts my touches and typing as activity, so that it locks when I stop using it. [M1]
27. As a user, I want the database to lock when the screen turns off, so that a phone left on the table is safe. [M1]
28. As a user, I want a lock to clear everything decrypted from memory and, except when it locked because I left the app, the clipboard content it wrote, so that nothing readable is left behind and I can still paste. [M1]
29. As a user, I want the app's content hidden in the recent-apps overview and blocked from screenshots and screen recording, with a setting to allow capture, so that my passwords don't leak through screen images. [M1]
30. As a user, I want every reveal or copy of a password or protected field to ask for my fingerprint, face or screen lock, with an optional grace period, so that someone with my unlocked phone cannot read secrets freely. A phone without a screen lock shows them directly, as on iOS. [M1]

### Browsing

31. As a user, I want the database to open on KeeForge's home tiles (All, Codes, Tags, Recycle Bin) with counts, followed by the top-level groups, so that I recognise KeeForge immediately. [M1]
32. As a user, I want to hide the home tiles, so that I see only my groups if I prefer. [M1]
33. As a user, I want to open groups and see their subgroups and entries, so that I can navigate my structure as on my Mac. [M1]
34. As a user, I want to browse by tags, including tags inherited from groups, so that I can find entries across groups. [M1]
35. As a user, I want to open the Recycle Bin from its tile and see where each entry came from and when it was deleted, so that I can find something I deleted. [M1]
36. As a user, I want "All Entries" to leave out the recycle bin, so that deleted entries don't clutter my list. [M1]
37. As a user, I want to sort by Title, Date Created, Date Modified or Database Order, ascending or descending, so that lists appear in the order I think in. [M1]
38. As a user, I want entry rows to show icon, title, username and badges such as "Expired" and a verification code badge, and optionally the password strength, so that I can pick the right entry at a glance. [M1]
39. As a user, I want Android's back gesture, including the predictive back preview, to move up through groups, so that navigation feels native. [M1]
40. As a user on a foldable or tablet, I want the list and the entry side by side, so that the larger screen is useful. [M1]

### Search

41. As a user, I want to search title, username, URLs, notes and tags, ignoring case and accents, so that I find an entry however I remember it. [M1]
42. As a user, I want search to include protected custom fields without revealing them, with a setting to turn that off, so that I can find entries by secret field contents safely. [M1]
43. As a user, I want search to cover the whole database except the recycle bin and groups hidden from search, so that results are relevant. [M1]
44. As a user, I want search reachable from the top bar of every list, so that finding something is always one tap away. [M1]

### Entry detail

45. As a user, I want to see an entry's username, password, URLs, verification code, notes, custom fields, group, tags, dates and expiry, so that I have everything at hand. [M1]
46. As a user, I want the password hidden until I ask, then shown with letters, digits and symbols in different colours and a strength rating, so that I can read it aloud or type it on another device. [M1]
47. As a user, I want to open an entry's URL in my browser, so that I can go straight to the site. [M1]
48. As a user, I want field references (`{REF:…}`) shown as the value they point to, so that entries using them read correctly. [M1]
49. As a user, I want to see an entry's history versions, so that I can look up an old password. [M1]
50. As a user, I want an expired entry to say "This entry has expired", so that I know to change it. [M1]

### Copying

51. As a user, I want to copy username, password or verification code from the entry detail and from a row's long-press menu, so that I can paste them elsewhere. [M1]
52. As a user, I want copied secrets marked as sensitive, so that Android doesn't show them in its clipboard preview. [M1]
53. As a user, I want the clipboard cleared after a timeout (10 Seconds, 30 Seconds, 1 Minute, Never; default 30 Seconds), so that a password doesn't stay there. [M1]

### Verification codes

54. As a user, I want the verification code with a countdown on the entry, so that I can enter it before it changes. [M1]
55. As a user, I want a Codes list across all groups, showing each code large and grouped in threes, so that I can use the app as my authenticator. [M1]
56. As a user, I want codes stored as `otpauth://` URIs and KeePass `TimeOtp-*` fields to work, so that codes set up in KeePassXC or KeeForge both appear. [M1]

### Autofill

57. As a user, I want to choose the app as my Android Autofill service, so that it offers my logins in other apps and in the browser. [M1]
58. As a user, I want Autofill to suggest logins whose website matches the page I'm on, by host and registrable domain, so that I don't get logins for other sites. [M1]
59. As a user, I want Autofill to suggest logins for an Android app based on the app's package, so that native apps work too. [M1]
60. As a user, I want Autofill to show strict matches first and possible matches after, with a way to see all logins, so that I can still fill an unusual site. [M1]
61. As a user, I want Autofill to fill username and password together, so that I sign in with one tap. [M1]
62. As a user, I want to fill or copy the verification code after a login fill, so that two-factor sign-in is quick. [M1]
63. As a user, I want to unlock with my fingerprint inside the Autofill flow, so that I don't have to open the app first. [M1]
64. As a user, I want to choose per database whether it is included in Autofill, so that work logins don't show up in private apps. [M1]
65. As a user, I want expired entries never filled automatically, so that I don't sign in with a password I meant to replace. [M1]
66. As a user, I want Autofill to work offline from the cached copy and never use the network, so that filling is fast and private. [M1]

### Look and language

67. As a KeeForge user, I want the same colours, typography, icons and wording as KeeForge, so that the Android app feels like the same product. [M1]
68. As a user, I want Android's dynamic colour to set the accent, while KeeForge's own palette stays for surfaces and states, so that the app fits my phone and still looks like KeeForge. [M1]
69. As a user, I want light and dark mode, Android's font scaling and screen reader support, so that the app works for me whatever my settings. [M1]
70. As a user, I want the app in my language (English, German, French, Spanish, Italian, Russian, Japanese, Simplified or Traditional Chinese), with the same terms KeeForge uses, so that it reads naturally. [M1]
71. As a user, I want settings grouped like KeeForge's (Security, Autofill, Display, About) with KeeForge's defaults, so that I don't have to relearn them. [M1]

### Editing and saving

72. As a user, I want to create, edit and delete entries and groups, so that I can maintain my database on the phone. [M2]
73. As a user, I want deleted entries moved to the recycle bin, so that I can undo a mistake. [M2]
74. As a user, I want a generated password when I create an entry, so that new passwords are strong. [M2]
75. As a KeeForge user, I want the app to refuse to overwrite the file when it changed elsewhere since I opened it, and to tell me how to resolve it, so that edits from my Mac or iPhone are never lost. [M2]
76. As a user, I want a backup of the previous file before every save, so that a bad save can be undone. [M2]
77. As a KeeForge user, I want everything the app doesn't understand (other apps' data, unknown fields, history, attachments) kept exactly as it was, so that saving on Android never damages my database for other KeePass apps. [M2]
78. As a user, I want to know whether a save to Google Drive or OneDrive really reached the file, so that I don't assume a change is stored when it isn't. [M2]

### Release

79. As a user, I want to install the app from Google Play, so that I get updates automatically. [M3]
80. As a user, I want a clear privacy policy and accurate data safety information, so that I can trust a password manager from the store. [M3]
81. As a user, I want to find the app's source code, so that I can verify what it does (GPL-3.0). [M3]

### Maintainer

82. As the maintainer, I want to pull upstream KeeForge changes into the fork without conflicts, so that the shared test databases and docs stay current. [M1]
83. As the maintainer, I want the iOS sources untouched by Android work, so that upstream merges stay clean. [M1]
84. As the maintainer, I want the KDBX core behind one interface, so that the spike's outcome doesn't change the rest of the app. [M1]
85. As the maintainer, I want only fast tests, including a fast app-start smoke test, on every push to a milestone branch and on its pull request into `dev`, and the slow emulator suite only toward `main` and daily, so that feedback on every change takes minutes, not an hour. [M1]
86. As the maintainer, I want a missing translation to fail the tests, so that no locale ships with gaps. [M1]
87. As the maintainer, I want internal test builds uploaded to Play's internal track, so that I can install every milestone build on my phone. [M1]
88. As the maintainer, I want the app name and app ID fixed before the first Play upload, so that I never end up with a permanent ID I don't want. [M1]

## Implementation Decisions

### Modules

- **Database session** (Kotlin, no Android dependencies): the deep module the UI and the Autofill service talk to. Its interface is small:
  - *open* a database from its file bytes and master key parts (password, key file), returning an unlocked session or an open failure whose kinds mirror KeeForge's failure titles (wrong credentials, not a KeePass database, unsupported format, key derivation too demanding, damaged file);
  - on a session: the home overview (tile counts, top-level groups), a group's contents, tags, recycle bin, search, entry detail, a protected value on request, the verification code at a given instant, Autofill candidates for a website domain or an app package, and *lock*.
  - The clock and the source of randomness are passed in.
  - Secrets are re-encrypted in memory under a fresh per-session key right after parsing and decrypted only on request; lock discards the key and every derived structure (mirrors KeeForge's session-key model).
  - Search fields, accent and case folding, scope and sort orders follow KeeForge's rules.
- **KDBX core** (behind the session; the spike led to an own Kotlin core, neither option below, see ADR 0001):
  - Option A: KeeForge's `KDBXKit`, `KDBXXML`, `OneTimeCodes` and `SiteMatching` packages compiled with the Swift SDK for Android and called through a generated JNI bridge. Needs small shims (swift-crypto in place of CryptoKit and CommonCrypto, system random, zlib, FoundationXML, a memory-wipe replacement). Changes to those packages stay upstreamable, so they are made as portability guards, not forks.
  - Option B: an established Kotlin/JVM KDBX library, plus Kotlin ports of `OneTimeCodes` and `SiteMatching`.
  - The spike decides, the decision is recorded as the fork's first ADR, and only the chosen option stays in the code.
- **Platform adapters** (Android):
  - *Database file access*: system file picker with persisted permission; an encrypted copy in app-private storage, refreshed on each open when the provider is reachable; read-only in M1.
  - *Biometric key store*: Android Keystore key that requires strong biometrics and is invalidated on enrolment change; it protects the derived composite key, never the master password. The "Require Master Password" interval is checked by the app on every read; a clock set back counts as expired.
  - *Clipboard*: copies marked sensitive; timed clearing, also of unknown content when the app is in the background and cannot tell; a lock clears the app's content, except when the app was left (ADR 0002).
  - *Screen protection*: secure window flag (blocks screenshots, recording and the recent-apps preview), on by default, capture part switchable.
  - *Lock triggers*: app to background, screen off, inactivity timeout.
- **Autofill service**: an Android Autofill service in the same app. It derives the website domain or app package from the request, asks the database session for candidates, fills username and password, and offers the verification code. It never uses the network. Expired entries are never filled automatically.
  - It uses the app's unlocked database session when there is one; otherwise it shows its own unlock with the biometric prompt. The same lock rules end both.
  - Key derivation would run on most fills, because the app locks in the background. The Autofill ticket measures this and decides whether to keep the derived key per file version, as KeeForge's `ExpressUnlockKey` does.
  - *Suggestion index* (KeeForge's "Quick AutoFill", default on, switchable per database): for databases included in Autofill, a small index in app-private storage holds site, username or title, and entry ID, so suggestions appear before unlock; choosing one asks for biometrics and reads the password from the database. The index never holds passwords, expired entries or groups hidden from search, and is rebuilt on each unlock and deleted when the database is removed.
- **UI**: Jetpack Compose with Material 3 Expressive.
  - KeeForge's design tokens (`docs/design-system/tokens.json`) map onto Material colour roles: ground and card surfaces, label colours, the digit and symbol colours for passwords, success, warning and danger; dynamic colour supplies the accent. Brand colours stay for icon and launch only.
  - KeeForge's own parts (home tiles, entry icons, badges, strength meter, coloured passwords, verification code rows) are redrawn in Material idiom; everything else is a standard Material component.
  - Android navigation: predictive back, top app bar with search, floating action button for "New" (M2), bottom sheets for menus and pickers, adaptive list-detail layout.
  - KeeForge's content rules apply unchanged: Title Case for buttons and titles, sentence case for messages, no emoji, colour never carries meaning alone.
- **Strings**: Android string resources in all nine KeeForge locales from the first string, reusing KeeForge's existing translations where the text is the same, following `docs/i18n/glossary.md`. Apple-only names are replaced by the Android equivalent (Face ID → biometric unlock, Files → file picker). New Android-only terms are added to the glossary when they first recur.
- **Behaviour defaults** (from the iOS app): Lock When App Goes to Background on; Auto-Lock Timeout Immediately; Clipboard Clear Timeout 30 Seconds; Require Master Password Never; Authentication Grace Period Always Ask; Search Protected Fields on; screen capture protection on; Show Password Strength off; sort Title ascending; Auto-Unlock off.
- **Platform targets**: minimum Android 12 (API 31); target the API level Google Play currently requires; phones first, adaptive layouts for foldables and tablets.
- **Name and app ID**: working title until a dedicated M1 ticket fixes the name, icon and app ID, before the first upload to Play's internal track. No KeeForge name or icon in any Play listing without the maintainers' consent.

### Repository and process

- The Android app lives in `android/` as a Gradle project. Android work does not modify the iOS sources; shared assets (test databases, design tokens, glossary) are read in place, not copied.
- Upstream KeeForge's iOS workflows are disabled in the fork through GitHub's workflow settings, not by editing their files, so upstream merges stay conflict-free. The Android workflow runs the test tiers below.
- Upstream changes are merged into the current milestone branch with a merge commit, never squashed or rebased.
- Branches: `main` (releases), `dev`, `milestone/<slug>` per milestone. All development happens on the milestone branch, without pull requests per ticket; one pull request merges the finished milestone into `dev`. Tickets are GitHub Issues on the fork, grouped by GitHub milestones.
- The fork is GPL-3.0 like KeeForge, and the Android app is too.
- `docs/threat-model.md` gains the Android app's assets, trust boundaries and controls in the same change that introduces each of them (key store, file access, Autofill service, clipboard, screen protection).

## Testing Decisions

- **What a good test is**: it checks behaviour a user or caller can observe through an agreed seam, never internals, and survives a rewrite of the implementation. Expected values come from independent sources: the documented fixture passwords and contents, RFC 6238 test vectors, KeeForge's language-neutral site-matching cases, and KeePassXC as an outside oracle for anything written (M2).
- **Development is test-first** (Matt Pocock's `tdd` skill): one vertical slice at a time, red before green, tests only at the agreed seams.
- **Fast first, slow last**: every push to a milestone branch, and its pull request into `dev`, runs only fast tests (minutes). Slow tests never run there. The emulator suite is built at the end, in the `play-release` milestone.
- **Seam 1, the database session** (module tests, every pipeline): plain JVM tests that open the databases in `TestFixtures/` with their documented credentials and assert what a user would see: tile counts, group contents, search results, entry fields, verification codes at a fixed instant, Autofill candidates for given domains and packages, failure kinds, and that lock leaves nothing readable. The same tests decide the spike: an option passes when every fixture opens except the two `challenge-response*.kdbx` databases, which need a hardware key (out of scope). Catches format, crypto and KeeForge-behaviour errors; misses everything Android-specific.
- **Seam 2, the running app**:
  - *Smoke test*, part of the fast tests: the app starts on the JVM (Robolectric, no emulator), opens a fixture database, unlocks and shows its entries.
  - *Emulator suite*, built last and run only toward `main`, on release tags and daily: biometric unlock with the emulator's simulated fingerprint, auto-lock, clipboard clearing, screen protection, and Autofill filling a test login screen.
  - Catches platform integration errors; misses real cloud providers and real hardware.
- **Mocks only at system boundaries**: clock, randomness, clipboard, key store and file access. Never the app's own modules.
- **Manual checklist** per milestone for what automation cannot reach: Google Drive, OneDrive and a WebDAV app through the file picker on a real phone, and biometric enrolment change on a real device. Prior art: `docs/checklists/2026-07-04-webdav-manual-e2e-checklist.md`.
- **Translations**: a module test fails when any string lacks a translation in one of the nine locales.
- **Prior art in the repo**: the fixture set and its README in `TestFixtures/`; `KDBXCompatibilityTests`, `KDBXParserTests` and `KDBXRoundTripTests` in `KeeForgeTests/`; the package tests of `KDBXKit`, `KDBXXML`, `OneTimeCodes` and `SiteMatching`; the site-matching vectors in `TestFixtures/browser-bridge/site-matching.json`; the KeePassXC compatibility gate in `ci_scripts/` (M2).
- **Fixture gaps to close**: no Argon2id fixture and apparently no fixture with field references; both are added through the existing fixture generator.

## Out of Scope

- Editing and saving in milestone 1 (they are milestone 2).
- Attachments, passkeys, database creation, hardware keys (YubiKey), favicons: later milestones.
- Built-in cloud clients (Google Drive, OneDrive, WebDAV, Dropbox): later milestones; until then the system file picker covers them.
- KeeForge's browser extension and bridge, SSH agent, tip jar, Mac update checker, CloudKit sync.
- Merging two changed versions of a database (conflict detection is in M2; merging is a later decision).
- Writing KDBX 3.1 files.
- Wear OS, Android TV, Android Auto.
- Any change to the iOS or Mac apps.

## Further Notes

- **Autofill differs from iOS by design**: KeeForge's iOS extension runs in a separate process with its own session; Android's Autofill service runs in the app, so it shares the unlocked session (Q16).
- **Research before milestone 2**: whether Google Drive and OneDrive, through the file picker, reliably deliver the latest version and accept writes with a way to detect conflicts. If not, the built-in Google Drive client moves earlier.
- **Research in milestone 1**: how reliably an app can clear the clipboard on current Android versions once it is in the background.
- **Spike criteria** (first ticket of M1, time-boxed to two working days): every database in `TestFixtures/` opens on a real phone, except the two `challenge-response*.kdbx` databases, which need a hardware key; the database session tests run on a plain JVM on the CI host, which for option A means building the Swift core for Linux as well; unlocking takes at most twice as long as KeeForge on the owner's iPhone with the same file; the app grows by at most about 30 MB, beyond that the owner decides; the build runs in GitHub Actions. The spike also lists the KeeForge logic outside the packages (parsing into entries and groups, field references, search) and whether option A bridges or ports it. Otherwise option B.
- **Brand**: the maintainers of KeeForge are asked whether they want an official Android edition. Until they agree, the app has its own name and icon.
- **Play account**: personal accounts created after November 2023 need a closed test with at least 12 testers over 14 days before production; the owner checks the account in Play Console.
