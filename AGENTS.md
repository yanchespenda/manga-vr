# AGENTS.md

A native Meta Quest 3/3S manga and comic reader that uses a self-hosted Suwayomi-Server
as its backend. Browse the library in a window, read in an immersive room.
Kotlin, Jetpack Compose, Meta Spatial SDK. The roadmap is in `PLAN.md`; work one stage at a time.

## Build check

`./gradlew check :app:quest:assembleDebug` must pass before you call any task done.
Requires JDK 21 and the Android SDK (`sdk.dir` in `local.properties`).
Report the actual result. If it fails, say so and show the error.

## Modules

- `app/quest`: activity, panel registration, immersive scene, wiring. The only buildable app.
- `ui`: Compose screens and theme.
- `core`: domain models, use cases, reader state. No Android UI or Spatial SDK imports.
- `infra`: Suwayomi client (GraphQL and images), local server discovery, auth, cache, settings storage.
- `platform`: wrappers around Spatial SDK (panels, input, window/immersive transitions).
- `build-logic`: Gradle convention plugins.

Keep logic in `core` and `infra` so it can be unit tested without a headset.
`ui` and `platform` depend on `core`. Nothing depends on `app/quest`.

## Sources of truth

- Spatial SDK: read the official docs and samples before using an API. Do not rely on
  memory for class names, Gradle coordinates, or versions. Notes live in `docs/spatial-sdk-notes.md`.
- Suwayomi: use the introspected schema in `infra/src/main/graphql/schema.graphqls`.
  Do not invent fields or endpoints.
- Hotaru (https://github.com/Anthonyy232/Hotaru) is a read-only reference for patterns,
  expected in a sibling folder. It is MPL 2.0: write our own code. If a file is copied or
  adapted from it, keep its license header and list it in `NOTICE.md`. Never use Hotaru's
  name, logo, or branding assets.

## Server setup

- The server address is entered in the app on first launch, never baked into the build.
  `SUWAYOMI_*` variables are for development and integration tests only.
- The connect dialog lists servers found automatically and always offers manual URL entry.
  Discovery is a convenience; nothing may depend on it succeeding.
- Discovery scans only the headset's own private IPv4 subnet (at most a /24) on port 4567,
  only while the connect dialog is open, and never sends credentials.

## Verification

- Non-VR logic: unit tests (JUnit, MockWebServer). Add or update tests with every change to `core` or `infra`.
- UI, input, sharpness, and comfort can only be verified on a headset. You cannot see the
  headset. For such changes, end with a short numbered test script for the owner to run
  on the Quest, and state plainly that the change is unverified until they report back.
- Do not claim something "works" on the strength of a successful build alone.

## Conventions

- Kotlin official code style. No wildcard imports. Coroutines and Flow for async work.
- Dependency versions go in `gradle/libs.versions.toml` only.
- User-facing strings in resources, English first.
- No secrets, server addresses, or credentials in the repo. Use `local.properties` or
  environment variables (`SUWAYOMI_URL`, `SUWAYOMI_USER`, `SUWAYOMI_PASSWORD`) for integration tests.
- Small, focused commits with a message that says what changed and why. The subject starts with its kind:
  `feat:`, `fix:`, `ref:` (refactoring), `docs:`, `test:`, `build:`, `ci:` or `chore:`.

## Ask first

- Adding a new third-party dependency beyond those named in `PLAN.md`.
- Changing module boundaries or the stage order in `PLAN.md`.
- Publishing a release, pushing to a remote, or anything that sends data outside the local network.
- Deleting files you did not create.

## When stuck

If the same problem fails twice, stop, write down what you tried and what you observed,
and ask. For Spatial SDK problems, re-read the docs or the matching sample before a third attempt.
