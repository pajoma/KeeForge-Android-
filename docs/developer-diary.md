# Developer diary

The fork's Android work, newest first: what happened and what it taught. Current state is in [handover.md](handover.md), decisions in [adr/](adr/).

## 2026-12-22 to 2026-12-25: first version of `read-and-fill`

- Chose an own Kotlin KDBX core after the spike ([ADR 0001](adr/0001-android-kdbx-core-in-kotlin.md)) and built the session module, the app and its Autofill service on the milestone branch. Tickets #3 to #14, #18 and #19 have code; #7 and #9 are closed, the others wait for checks on a phone.
- The app ran on a Chromebook's Android only: native Argon2, six databases, clipboard clearing, and the release build from unlock to lock. Biometrics and real Autofill fills have never run.
- The device showed what Robolectric did not: an empty list hid the "No Databases" message from screen readers, and Material's extended button reads only its icon's label.
- R8 renames route classes. Comparing routes by class name worked in debug builds and would have broken the lock redirect in the release build. Compare them through Navigation, and try the release build on a device.
- UI tests timed out while another job kept the disk busy. The same tests passed in CI and later on the idle machine, so the waits now allow 60 seconds. Check the machine's load before looking for a bug.
- Most of the app was not written strictly test-first. The late fixes have tests that were seen failing without them.
- The owner settled three contradictions between spec and code and set the rule to follow iOS ([ADR 0002](adr/0002-android-follows-ios-behaviour.md)).
