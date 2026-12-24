<p align="center">
  <img src="design/brand/logo.png" alt="StrapTrace" width="360">
</p>

An open-source Android app that records ECG from a Polar H10 chest strap and keeps the history on your phone.

> StrapTrace records and displays a single-lead signal from a Polar H10. It is not intended to diagnose, treat, or rule out medical conditions. Do not use it for emergencies.

**Status: early.** Version 0.1.0 connected to a real H10 and recorded, saved and displayed a session. Version 0.4.0, a full redesign, has been built and tested on a phone. Dropouts, long recordings and crash recovery still need more testing.

## What it does

- Finds your H10 and says in plain words what to check when it can't
- Runs a 15-second signal check by itself before recording
- Offers simple recording lengths (30 seconds, 5 minutes, 30 minutes, or until you stop, for up to 24 hours)
- Shows a medical disclaimer before every recording
- Records with the screen off, reconnects after dropouts and marks every gap
- Recovers what was captured if the app is killed
- Shows a simple summary first, with the full waveform, zoom and technical data one tap further
- Shares a readable ECG image and summary with an AI app you choose, after showing exactly what will be sent
- Keeps a history with notes
- Follows the phone's light or dark theme and text size
- Exports CSV (raw samples) and PDF (summary and ECG strips)

## Privacy

The app has no internet permission, no account and no analytics. Recordings are excluded from cloud backup and leave the phone only when you save a copy or share one. Sharing goes through the Android share sheet to the app you pick, whose own privacy terms then apply. The strap's serial number is left out of the shared image and text.

## Requirements

- Android 12 or newer
- Polar H10

## Install

There is no app store listing. [Build the APK](#build), then either:

- connect your phone with USB debugging on and run `adb install -r app/build/outputs/apk/debug/app-debug.apk`, or
- copy the APK to your phone, open it, and allow installing from that source when Android asks.

> **Before you update or uninstall:** uninstalling deletes every recording. An update installs over the app only if it was signed with the same key, so an APK built on another computer usually won't. Save copies of anything you want to keep first.

## How to use it

> **Note:** StrapTrace can't tell you whether your heart is healthy. Labels such as "Good signal" describe how clear the recording is, nothing more. If you have chest pain, trouble breathing or feel faint, call your local emergency number.

1. **Put on the strap.** Wet the two pads on the back, then wear it snugly just below your chest, against your skin. Close other fitness apps that may be using it.
2. **Tap Start recording.** The first time, the app shows how to wear the strap and asks for permission to find nearby devices. It then connects by itself.
3. **Wait for the signal check.** Sit still for about 15 seconds. If the signal isn't good enough, the app says what to fix. You can check again or record anyway.
4. **Choose a duration and tap Start recording.** Keep the phone near you. You can lock the screen.
5. **Finish.** Timed recordings stop and save by themselves. To end sooner, tap **Stop recording**, then **Stop and save**.
6. **Review it.** Open the summary, or **Advanced details** for the full waveform and technical data. Earlier recordings are under **History**.
7. **Disconnect when you're done.** Go to **Settings > Disconnect** before taking the strap off, to save its battery.

**To share with an AI app:** open a recording, tap **Share with AI**, choose what to include, then tap **Choose an app**. If the app receives only the image, go back, tap **Copy the text** and paste it into the chat. AI answers can be wrong and don't replace a doctor.

**To save a file:** open a recording and choose **PDF report** or **Raw data (CSV)** under **Save a copy**.

### If something goes wrong

| Problem | Try this |
|---|---|
| The strap isn't found | Wear it first, because it only switches on against skin. Wet the pads, check Bluetooth is on, and close other fitness apps |
| Permission was refused | Open the app's settings in Android, tap **Permissions**, and allow **Nearby devices** |
| The signal is poor | Wet the pads again, tighten the strap a little, sit still and relax your arms |
| The strap disconnects while recording | Move closer. The recording continues and the missing part is marked |
| Recording stops when the screen is locked | Turn off battery optimisation for StrapTrace in Android's settings |

## Build

With JDK 17 and the Android SDK (platform 36) installed:

```sh
./gradlew testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`.

## Layout

| Path under `app/src/main/java/io/github/straptrace/app` | Contents |
|---|---|
| `core` | Timeline and gaps, signal quality, file format, storage, CSV. No Android code |
| `sensor` | Polar SDK adapter |
| `recording` | Foreground service |
| `export` | PDF, shared image and share sheet |
| `ui` | Screens and waveform |

## Design

[design/README.md](./design/README.md) explains the redesign. Open [design/prototype.html](./design/prototype.html) in a browser to try every screen without a phone.

## Limitations

- The signal quality thresholds are provisional and need tuning against real recordings.
- The waveform is shown unfiltered.
- ECG lost while the phone is out of range cannot be recovered; the H10 does not store ECG.

## Contributing

Bug reports, device test results and pull requests are welcome. Start with [CONTRIBUTING.md](./CONTRIBUTING.md). Please don't post your own ECG recordings in public issues.

## Licence

StrapTrace is under the [Apache License 2.0](LICENSE). It uses the [Polar BLE SDK](https://github.com/polarofficial/polar-ble-sdk), © Polar Electro Oy, under the [Polar SDK License](https://github.com/polarofficial/polar-ble-sdk/blob/master/Polar_SDK_License.txt), which is separate from this project's licence. StrapTrace is not affiliated with or endorsed by Polar.
