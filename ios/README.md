[Português](README.pt-BR.md)

# SF Route, the recording app

An iPhone app that records a trip and exports it as a file for the system. It records only while you ask it to, keeps
everything on the phone and needs no internet to record (the map behind the path does).

<img src="../docs/images/en/app.gif" width="300" alt="App animation: trip list, recording, recorded trip and vehicle">

| Trips | Recording | Recorded trip | Vehicle |
|---|---|---|---|
| <img src="../docs/images/en/app-trips.jpg" width="200" alt="Trips"> | <img src="../docs/images/en/app-recording.jpg" width="200" alt="Recording"> | <img src="../docs/images/en/app-trip.jpg" width="200" alt="Recorded trip"> | <img src="../docs/images/en/app-vehicle.jpg" width="200" alt="Vehicle"> |

You need a Mac with [Xcode](https://developer.apple.com/xcode/) (Apple's tool to build apps) and
[XcodeGen](https://github.com/yonaskolb/XcodeGen), which creates the Xcode project from `project.yml`:

```bash
brew install xcodegen
```

## Run on your iPhone

```bash
make ios-project
```

Open `ios/RouteRecorder.xcodeproj`, choose your Apple account under *Signing & Capabilities* (*Team*), pick your iPhone
at the top and press Run. With a free account the app stops opening after 7 days; build it again to renew.

## Use

Before setting off, tap **Change** (above the record button) and tell the vehicle: car, motorcycle or truck and, if you
wish, height, width and weight. A phone cannot measure these. The vehicle goes in the exported file.

1. Tap **Record trip** and allow location "While Using the App". Recording goes on with the screen locked.
2. Tap **Stop** at the end.
3. Open the trip and tap **Export file**. Send it to the computer (AirDrop, Files).
4. In the web interface, "Recordings" tab, **Import GPX or JSON**. The vehicle declared in the file is used, and the web planner takes its measures.

A position is kept at most every 2 seconds. Positions from before you tapped "Record" are left out (the iPhone often hands over the
last one it remembered first). Trips stay out of the iCloud backup; delete them in the app when you no
longer need them. The exported file shows where you were: treat it as personal data.

## Look

The app shares the web interface's identity: the logo, the colors (the **Claro** theme when the iPhone is light, **Neon**
when it is dark) and slightly rounded corners. It follows Apple's
[interface guidelines](https://developer.apple.com/design/human-interface-guidelines/): it follows the system's appearance
and text size, works with the phone on its side and asks before deleting. It collects no data, and says so in its privacy
file (`App/PrivacyInfo.xcprivacy`).

## Code

| Folder | What it holds |
|---|---|
| `TrackKit/` | The recording, its storage and the exported file; tested on the Mac with `make ios-test` |
| `App/` | The screens (SwiftUI) and the reading of the position |

`make ios-build` builds the app for the simulator.
