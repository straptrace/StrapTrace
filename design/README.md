# StrapTrace redesign

| Logo | Icon |
|---|---|
| <img src="brand/logo.png" alt="StrapTrace logo" width="280"> | <img src="brand/icon.png" alt="StrapTrace icon" width="120"> |

This is the design behind version 0.4.0. Open [prototype.html](./prototype.html) in a browser for the clickable flow, all screens with their variants, and the design system. It works offline and has light, dark and large-text switches.

## The idea: always show where you stand

Every screen answers one question at the top, in a picture or a coloured banner: is the strap there, is the signal good, was it saved, what will be shared. Below it is one main button.

- **The strap** is drawn on Home and while connecting, faded when it is not there.
- **The banner** says how things are in a few words, then what to do.
- **The trace** is always your real signal. The app never draws a simulated one, and a trace that has stopped arriving fades, so it can't be mistaken for a live one.

## Who it is for

| | Everyday user | Advanced user |
|---|---|---|
| Wants | To record without help and know it worked | To inspect the signal and judge its quality |
| Worries | "Am I doing this right?" | "What did the app do to my data?" |
| Gets | One clear action per screen, plain words | Full waveform, noise map, metadata, raw data |
| Where | The default | "Advanced details", or always on with one setting |

## Journey

```text
Home -> Connect (wear, connect, ready) -> Signal check -> Recording -> Recording saved -> Summary -> Share with AI
          |                                 |               |                                |
          |                                 |               |                                +-> Advanced details
          |                                 |               +-> weak signal, strap lost: keeps recording, says what to do
          |                                 +-> weak signal: check again, or record anyway
          +-> no permission, Bluetooth off, not found, strap busy: what to check, then try again
```

The "wear" step appears only before the first connection. Connecting is skipped altogether when the strap is already connected. Home, History and Settings are the only three tabs.

## Principles

1. **One main action per screen.** It is always the filled button.
2. **Say what to do, not what failed.** "Wet the pads", not "electrode contact low".
3. **Connection and signal are different problems.** They have different fixes, so they never share a message.
4. **Never lose a recording quietly.** Gaps are marked, interruptions are saved, and Stop asks first.
5. **Describe the recording, never the heart.** Labels always say "signal", as in "Good signal".
6. **Technical data is one deliberate tap away.**

## Decisions

| Decision | Reason |
|---|---|
| "Start recording" is always the button on Home, even with no strap | People come to record, not to connect. The app handles connecting on the way |
| The wearing guide is shown once | Useful the first time, in the way after that. It stays under "How to wear the strap" |
| The signal check starts by itself | It was an extra tap that nobody needed to think about |
| Duration and safety note are on "Signal check" | Replaces a separate screen and a pop-up. The note stays pinned in view above the button |
| Heart rate is not in the simple summary | The summary stays free of statistics. It is under advanced details, marked as an estimate |
| The share button says "Choose an app" | StrapTrace can't promise how another app handles the data |
| No back arrow while recording | Stop is the only way to end a recording |
| "Recording saved" is not coloured green when the signal was poor | Saved is not the same as useful, and the next step is different |
| Advanced details is its own screen | Zooming and swiping need room, and the summary stays short |
| Wallpaper-based colours are off | Signal colours must mean the same thing on every phone |
| No location permission | Not needed on Android 12 and newer, which is the app's minimum |

## Sharing with AI

StrapTrace has no internet permission. It prepares files, then Android's share sheet passes them to the app the user picks.

| Item | Default | Why |
|---|---|---|
| Waveform image | On | A PNG of up to 30 seconds. Date, scale and quality are printed on it, in case the text is dropped |
| Recording details | On | Date, length, quality, sampling rate, sensor model, estimated heart rate |
| Question | On | The suggested prompt, editable or removable |
| All raw samples (CSV) | Off | Many apps accept only one attachment |
| Personal note | Off | It may contain anything. It can be edited for the share without changing the saved note |
| Strap serial number | Left out of the image and text | It identifies the user's device and does not help the answer |

The 30 seconds are the least noisy part, judged only by noise and gaps, never by rhythm. Sharing from advanced details uses the part on screen instead.

If an app drops the text, "Copy the text" lets the user paste it. If an app is missing from the list, turning off CSV usually makes more apps available.

## What the advanced view shows

Only values the app really has:

| Group | Values |
|---|---|
| Measured | Length, samples received, signal range, gaps, missing time |
| Calculated | Actual sampling rate, signal captured, time without notable noise, longest unbroken stretch |
| Estimated | Average heart rate, from the strap |
| Recording | Sensor, single lead, µV, no filtering, how it ended |

It does not show lead-off detection, noise in decibels, intervals or rhythm, because the app does not measure them.

## Design system

The "Design system" tab in the prototype shows every colour, component and text style in both themes. The code is in [Theme.kt](../app/src/main/java/io/github/straptrace/app/ui/Theme.kt) and [Common.kt](../app/src/main/java/io/github/straptrace/app/ui/Common.kt).

- **Colour:** evergreen for actions, on white with soft mint surfaces. Green, amber and red banners are only for status.
- **Status:** always a word, an icon and a colour together.
- **Surfaces:** a border groups things that belong together. A filled surface means status or the strap.
- **Icons:** one outlined family with a single stroke width, drawn for this app.
- **Illustrations:** drawn in code, so they follow the theme. The figure is neutral and the sensor has no maker's logo.
- **Type:** Roboto at Material 3 sizes. Timer digits have equal widths, so they don't jump.
- **Space:** 20 dp at the sides, 16 dp between blocks. Content is at most 600 dp wide on tablets.
- **Shape:** 56 dp main buttons with 14 dp corners, 16 dp corners on groups and banners.
- **Waveform:** a quiet grid in the app; standard pink ECG paper at 25 mm/s and 10 mm/mV in the PDF and shared image.
- **Motion:** rings while searching, a pulsing dot while recording, a short fade between screens. All respect the phone's "remove animations" setting.

## Validation

| Question | Answer |
|---|---|
| Can a non-technical person start alone? | Likely. First use is Start recording, Next, Continue, Allow, Start recording. **Needs testing with real people** |
| Is it clear whether the recording worked? | Yes. "Recording saved", with the duration and signal quality beside it |
| Can they recover from problems? | Yes. Each connection problem has its own checks and a retry; the prototype covers them |
| Are technical details meaningful? | Yes, and all come from stored samples or the strap |
| Is AI sharing quick? | Three taps from the summary: Share with AI, Choose an app, the app |
| Is it uncluttered? | One filled button per screen. A lost strap adds a quieter "Search again" above Stop |
| Is it accessible? | Text contrast is at least 5.2:1 in both themes. No sideways clipping at 200% text in the prototype. TalkBack is **not tested yet** |

The prototype's flows were run in Chrome: the full path, strap not found, permission refused, Bluetooth off, weak signal, strap lost and returned, stop confirmation, and reconnecting without the wearing guide.

## Still open

- Test with five people who have never seen an ECG.
- Check what ChatGPT and Gemini keep from a shared image, text and CSV.
- Tune the noise thresholds on real recordings. They are provisional, and they decide the labels.
