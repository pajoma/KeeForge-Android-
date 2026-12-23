# Manual checklist

For a real phone with a screen lock and an enrolled fingerprint or face. Note the phone, Android version and date with the result.

## File providers

For each of Google Drive, OneDrive and a WebDAV app:

- [ ] Add a database through "Add Database"; the list names the provider.
- [ ] Unlock it, restart the phone, unlock again without picking the file.
- [ ] Change the database elsewhere; the next unlock shows the change.
- [ ] Turn on flight mode; the database opens with the offline notice.
- [ ] Delete the file at the provider; the database still opens with the notice.

## Biometrics

- [ ] After one password unlock, biometric unlock opens the database.
- [ ] Enroll another fingerprint: the next attempt shows "Saved Unlock Key Unavailable".
- [ ] "Auto-Unlock" asks once after an automatic lock, not after "Lock Database".
- [ ] Revealing and copying a password asks for biometrics or the screen lock.

## Autofill

- [ ] Choose the app as Autofill service in its settings.
- [ ] Sign in to a website in Chrome and in Firefox, and to an app.
- [ ] A suggestion appears while the database is locked and fills after biometrics.
- [ ] The verification code is offered on the page that asks for it.
- [ ] Seconds from the biometric prompt to the filled login: ____

## Protection

- [ ] Recent apps shows no content; screenshots are refused.
- [ ] A copied password is gone after 30 seconds, with the app in the background and the screen on.
- [ ] Turning the screen off locks.
