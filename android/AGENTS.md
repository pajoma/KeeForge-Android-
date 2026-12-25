# Android

**Scope:** the native Android edition: a Gradle project with its own Kotlin KDBX core. It shares test databases, design tokens, wording and matching rules with the Apple apps, and no code. Decisions are in `../docs/adr/`, the plan in `../docs/specs/2026-12-07-android-port/epic.md`.

## Ownership

- `session/` (plain Kotlin, no Android types): the file format, unlocked sessions, search, verification codes, site matching. Screens and Autofill talk only to `Databases`, `DatabaseSession` and the values they return.
- `app/`: `Vaults` is the only place that opens, locks or removes a database. `VaultApplication` builds every long-lived object.

## Invariants

- Behaviour follows the iOS app; read its code before deciding a question the spec leaves open. Deviations are recorded in `../docs/adr/0002-android-follows-ios-behaviour.md`.
- The app has no network permission; the manifest removes it from merged libraries too.
- Autofill never reads through a file provider for the database, only the offline copy, so it cannot cause network traffic.
- Every protected value passes `SecretActions` (reveal, copy) or `AutofillActivity` (fill). List rows and `EntryDetail` only announce that a value is protected.
- `VaultAutofillService` handles names only. A website is believed only from a browser in `Browsers`.
- Passwords, search text and revealed values never go into saved instance state; use `remember`, not `rememberSaveable`.
- `SuggestionIndex` stores `Suggestion` and nothing else. A field added there is a threat-model change.
- Site rules are those of `../Packages/SiteMatching/AGENTS.md`.
- Every text exists in all nine locales, with KeeForge's wording where the String Catalog has it.

## Tests

- `./gradlew :session:test` opens the files in `../TestFixtures/`; `./gradlew :app:testDebugUnitTest` runs Robolectric. Both run in CI (`../.github/workflows/android.yml`).
- `TestApplication` replaces Argon2 and the key store, which need native code and hardware. Nothing else is mocked.
- What only a phone shows is in `docs/manual-checklist.md`.
- `public_suffix_list.dat` is a copy of <https://publicsuffix.org/list/public_suffix_list.dat>; replace it as a whole.
