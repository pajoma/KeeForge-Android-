# ADR 0002: Where the plan is silent or impractical, Android behaves like the iOS app

Date: 2026-12-25. Status: accepted by the owner. Tickets: #8, #10.

## Context

Three rules in the Android spec did not survive the implementation as written:

- A lock clears the app's clipboard content. The app locks when it goes to the background, so a copied password would be gone before it could be pasted.
- Every reveal or copy asks for biometrics or the screen lock. A phone without a screen lock has nothing to ask.
- Clearing touches only content the app wrote. In the background, Android hides whose content the clipboard holds.

## Decision

Android follows the iOS app's behaviour. A deviation needs a reason in Android itself and is recorded here.

- **Lock and clipboard, as on iOS:** a lock caused by leaving the app keeps the copied value until "Clipboard Clear Timeout". A manual lock, inactivity and the screen turning off clear it at once.
- **No screen lock, as on iOS:** protected values are shown and copied without a check when the phone has no protection set up (`KeeForge/Views/Components/EntryFieldRows.swift`).
- **Unknown clipboard content, different from iOS:** when the timeout ends in the background, the app clears the clipboard even though it may hold something the user copied elsewhere. iOS can tell whose content it is; Android cannot, and leaving it would keep passwords in the clipboard.

## Consequences

- Before settling a question about behaviour, read the iOS code, not only the spec.
- Copying a verification code still asks for the owner on Android and does not on iOS. That is a deviation without a reason, tracked in #20.
