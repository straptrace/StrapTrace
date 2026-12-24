# Contributing to StrapTrace

Thank you for helping. You don't need to write code: testing on a different phone is just as useful.

> **Protect your health data.** Issues and pull requests are public. Don't attach your own ECG recordings, CSV or PDF exports, or screenshots that show your strap's serial number. Describe the problem in words, or use made-up data.

## Report a problem

Open an issue with:

- the app version, from **Settings > About StrapTrace**
- your phone model and Android version
- what you did, what you expected and what happened
- whether it happens every time

StrapTrace is not a medical service, so please don't ask for help reading an ECG.

If you find a security or privacy problem, don't include the details in a public issue. Use **Report a vulnerability** on the repository's Security tab. If that isn't available, open an issue that only asks for a private contact.

## Help with testing

The most useful tests are in [section 4 of the plan](./PLAN.md#4-testing), especially:

- 60 minutes with the screen locked
- walking out of range and back
- force-stopping the app during a recording
- sharing to different AI apps, noting what each one keeps

Good results are worth reporting too.

## Set up the project

You need JDK 17 and the Android SDK with platform 36. Android Studio can install the SDK for you.

1. Fork the repository and clone your fork.
2. Tell Gradle where the SDK is: open the project in Android Studio, or set `ANDROID_HOME`.
3. Check that it builds:

   ```sh
   ./gradlew testDebugUnitTest assembleDebug
   ```

You don't need the project's signing key. Your build uses your own debug key, so Android won't install it over a copy signed with a different one. Uninstalling that copy deletes its recordings, so save them first.

The core logic can be tested without a strap. Anything that touches Bluetooth or recording needs a real Polar H10, because the app has no simulated signal.

## Make a change

1. For anything larger than a small fix, open an issue first so we can agree on the approach.
2. Create a branch from `dev`.
3. Keep the change to one topic, and match the style of the code around it.
4. Add a test in [CoreTest.kt](./app/src/test/java/io/github/straptrace/app/core/CoreTest.kt) when you change behaviour in `core`.
5. Run the command above. Pull requests are not built automatically, so say in yours that it passed.
6. Open a pull request against `dev`. Say what changed, why, and which phone you tested on. Add light and dark screenshots for visual changes.

The [README](./README.md#layout) shows where things are, and the [design notes](./design/README.md) explain the interface.

## Rules that don't bend

Changes that break these won't be merged:

- **No internet permission,** accounts, ads or analytics.
- **No diagnosis.** Don't interpret heart rhythm or suggest that someone is healthy or unwell. Signal quality must never be marked down because beats are irregular.
- **No simulated signal in the app.** Everything drawn as an ECG must be real samples.
- **Raw samples are stored unchanged,** and missing data is always shown as missing.
- **Nothing is shared without the user choosing it** and seeing what will be sent.
- **`core` stays plain Kotlin,** with no Android code.
- **Status never relies on colour alone,** and text must work at large sizes.

Discuss new dependencies in an issue first. Don't use Polar's logo, or wording that suggests Polar endorses the app.

## Licence

By contributing, you agree that your work is released under the [Apache License 2.0](./LICENSE). Only submit work you have the right to share.
