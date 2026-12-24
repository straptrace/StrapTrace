<img src="design/brand/icon.png" alt="StrapTrace icon" width="96" align="right">

# StrapTrace: version 1 plan

An open-source Android app that connects to a Polar H10, checks the signal, records ECG, and keeps an honest local history.

**Status:** Version 0.4.0 has been built and tested on a phone. Most of the device tests in section 4 are still to do. See the [design](./design/README.md) for the interface.

## 1. Decisions

| Area | Decision | Why |
|---|---|---|
| App | Native Kotlin, Jetpack Compose | Bluetooth, background recording and storage all need native code |
| Sensor access | Polar BLE SDK 9.1.0, behind our own `EcgSource` interface | Official route, and replaceable later |
| Builds | GitHub Actions | Every push to `main` is tested and built the same way |
| Android version | `minSdk 31` (Android 12), `targetSdk 36` | Covers Android 12 to 17 without location permission. See risk R1 |
| Storage | One append-only raw file and one properties file per session | A crash can lose only the last moments. No database or code generation needed |
| Network | No `INTERNET` permission | Android itself then blocks uploads |
| Waveform | Unfiltered, no simulated source | Nothing shown can be mistaken for something else |
| Our licence | Apache-2.0 | The Polar SDK keeps its own separate licence |
| App ID | `io.github.straptrace.app` | Matches the GitHub organisation that publishes it |

Toolchain: JDK 17, Gradle 8.14.4, Android Gradle Plugin 8.13.2, Kotlin 2.2.21.

## 2. Scope

**In version 1:** connect, signal check, live recording, summary, history, notes, delete, CSV and PDF export.

**Not in version 1:** accounts, cloud sync, analytics, HRV scores, rhythm detection, iOS, other sensors.

## 3. Design

```text
Polar H10 -> EcgSource -> RecordingService -> raw session file
                               |                    |
                               v                    v
                      live waveform, status   summary, history, export
```

| Package | Responsibility |
|---|---|
| `core` | Timeline and gaps, signal quality, file format, storage, CSV; plain Kotlin, no Android code |
| `sensor` | Polar SDK wrapper and connection states |
| `recording` | Foreground service |
| `export` | PDF, shared image and share sheet |
| `ui` | Screens, theme and waveform |

### Rules that protect accuracy

1. **Use sensor timestamps.** The H10 runs at 130 Hz ± 2%, so never calculate time from sample count.
2. **Handle clock resets.** The H10 clock resets when it shuts down. Store the phone's monotonic time with each batch so gaps across a reconnect are still measured correctly.
3. **Detect lost packets.** The SDK spreads the next packet's timestamps over the missing time; turn that back into a gap.
4. **Store raw samples unchanged.**
5. **Never draw across a gap.** Each continuous run of samples is its own segment.
6. **Don't judge heart rhythm.** Signal quality must not be marked down because beats are irregular.
7. **Show "Not available"** when a value can't be calculated reliably.

### Raw session file

Each batch is written as a block: stream-restart flag, phone time, sensor timestamps, samples in µV, and a checksum. On restart, the app keeps every valid block and marks the session as partial. Expected size is roughly 6 MB per hour.

### Signal check

Runs for about 15 seconds while the user stays still.

| Result | Meaning |
|---|---|
| No signal | No ECG samples arrived, or the trace is flat |
| Poor | Frequent gaps, clipping or heavy noise |
| Fair | Usable, with some noise or drift |
| Good | Continuous and stable |

The thresholds are provisional until tuned on real H10 recordings, both good and deliberately bad.

## 4. Testing

**Automated, on every build:** file writing and recovery from a cut-off file, gap detection, clock resets, signal quality on sample traces, CSV output.

**With a real H10 and phone:**

| Test | Expected result |
|---|---|
| 5-minute still recording | Good result, no unexplained gaps |
| 60 minutes with the screen locked | Complete recording |
| Walk out of range and return | Reconnects; gap visible and disclosed |
| Turn Bluetooth off mid-recording | Clear message; earlier data kept |
| Force-stop the app mid-recording | Session recovered and marked partial |
| Dry or loose strap | Poor or No signal, with advice |
| Walking or moving arms | Status reflects the noise |
| Remove the strap after stopping | H10 disconnects and switches off |
| Install an update | Existing sessions still open |
| Share with ChatGPT and Gemini, with and without CSV | Image and text arrive; note which app drops what |
| Refuse the permission, then allow it in settings | The app explains it, then continues by itself |
| Pinch, swipe and play in the details view | Smooth on a 30-minute recording |

## 5. Risks

| ID | Risk | Response |
|---|---|---|
| R1 | Polar's README says Android 13+, but the SDK source declares Android 8+ | Try `minSdk 31`; raise to 33 if the build or device tests fail |
| R2 | The phone maker's battery saver stops recording | Test with the screen locked; add guidance for affected phones |
| R3 | SDK updates break the app | Pin the version; keep the SDK inside `sensor` |
| R4 | Polar's licence restricts use of its name in app names and marketing | Keep the name StrapTrace; get written consent before any store listing |
| R5 | Users treat results as medical advice | Disclaimer in the app and PDF; no diagnostic wording |
| R6 | The signing key is lost | Private backup; without it, existing users can't update |

## 6. After version 1

1. HRV, movement overlay, event markers and EDF export
2. Play Store release: health declaration, privacy policy, Polar's consent, and 12 testers for 14 days on newer personal accounts
3. Our own Bluetooth code in place of the Polar SDK, for a fully open-source app
4. iOS

Rhythm or arrhythmia detection stays out: StrapTrace does not diagnose, and doing so could make the app a regulated medical device.
