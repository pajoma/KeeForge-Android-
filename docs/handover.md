# Handover: Android app

State on 2026-12-25. Milestone `read-and-fill`, branch `milestone/read-and-fill`, no pull request until the milestone is finished.

Read first: [android/AGENTS.md](../android/AGENTS.md) (rules and tests), the [spec](specs/2026-12-07-android-port/epic.md), the [decisions](README.md#adr--architecture-decisions-android), and the "Android app" section of the [threat model](threat-model.md).

## Where it stands

The read-only app is written: databases, browsing, search, codes, locking, biometric unlock and Autofill. It has run on a Chromebook, never on a phone.

## Open

- **On a phone, by the owner:** [manual checklist](../android/docs/manual-checklist.md): file providers, biometrics, Autofill, screen protection. Most open tickets wait for it. It also gives the unlock time for #3 and the fill time that decides whether Autofill keeps the derived key (#13).
- **Decision by the owner:** name, app ID and Play track (#15).
- **Code:** copy verification codes without asking (#20). Material 3 Expressive shapes and motion are not used yet (#6).
- **Before the pull request into `dev`:** disable the upstream iOS workflows on the fork. GitHub lists them only once they have run or are on the default branch, so it was not possible yet (#4).
- **Next milestone:** Google Drive and OneDrive research (#16) before saving is designed.
