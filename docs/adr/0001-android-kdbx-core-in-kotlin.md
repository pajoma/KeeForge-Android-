# ADR 0001: The Android app reads KDBX with its own Kotlin core

Date: 2026-12-23. Status: accepted. Ticket: #3.

## Context

The Android spec left the KDBX core open: reuse KeeForge's Swift packages (option A) or use a Kotlin library (option B). A spike compared them on a Linux laptop. No phone was available, so unlock time on a phone is still unmeasured.

## Findings

**Option A, the Swift packages (Swift 6.4.4 with its Android SDK)**

- The Swift runtime libraries the core needs (standard library, Foundation with ICU, FoundationXML, Dispatch) add 66 MB installed and 24 MB compressed for arm64 alone, after stripping. ICU is 40 MB of that. The spec's limit was about 30 MB.
- `KDBXKit` does not build outside Apple's platforms. It needs replacements for CryptoKit, CommonCrypto, `SecRandomCopyBytes`, `memset_s` and `XMLParser` (FoundationXML).
- Module tests on a plain JVM would need a second native build for Linux and a JNI bridge.
- Reading entries, groups, search and field references live in `KeeForge/Models/`, outside the packages, so they would have to be bridged or ported as well.

**Option B, kotpass 0.13.0 (MIT)**

- It rejects Twofish databases (`foreign-twofish.kdbx`).
- Its pure Kotlin Argon2 takes about 5 seconds on a laptop with the fixtures' settings (64 MiB, 14 iterations, 2 lanes). Bouncy Castle takes 1.3 seconds with the same settings.
- It drops XML elements it does not know (open pull request 46). Saving must keep them (milestone 2).
- Its last release is from September 2025.

## Decision

The app has its own KDBX core in Kotlin, in `android/session`, ported from `KDBXKit`, `KDBXXML`, `OneTimeCodes` and `SiteMatching`. The Swift sources and their test vectors are the reference; both sides are GPL-3.0.

Cryptography is never hand-written where a library covers it: Bouncy Castle (MIT) supplies Argon2, Twofish, ChaCha20 and Salsa20, and the platform supplies AES, SHA-2 and HMAC. On Android, Argon2 runs natively through argon2kt (MIT), which wraps the reference C implementation.

## Consequences

- Plain JVM tests open every fixture, with no emulator or native build.
- Fixes to KeeForge's packages do not reach Android by themselves. When an upstream sync changes one of the four packages, check whether the Kotlin port needs the same change.
- The spike's code is on the `prototype/kdbx-core` branch and is never merged.
