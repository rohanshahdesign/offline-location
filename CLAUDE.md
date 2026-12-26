# TowerPing

Android app that shares a location trail over SMS. It only goes online to download maps. Read `PRD.md` before changing behaviour.

## Current state
The app builds with `./gradlew assembleDebug`, which makes two builds: safer and enhanced (see "Two builds" in `PRD.md`). It has been installed on two real phones and a real text got through once. Offline maps have only been tested on an Android 10 emulator. Next:
1. Install the safer build from a browser in India with Play Protect on, and check it isn't blocked.
2. Measure battery with and without the wake lock (see "Battery" in `PRD.md`).
3. Add a map on a real phone and check it opens.
4. Work through the acceptance tests in `PRD.md`.

## Layout
`app/src/main/java/com/rohanshah/towerping/`
- `Codec.java`, `Point.java`: message format. Pure Java, no Android imports.
- `ShareService.java`: foreground service for GPS, queue and sending.
- `SentReceiver.java`: clears the queue after the network accepts a text.
- `DeliveredReceiver.java`: the operator's report that a text arrived.
- `BootReceiver.java`: carries on sharing after a restart or update.
- `Inbox.java`: takes in texts, however they reach the app.
- `TextActivity.java`: receives a text shared or selected in another app.
- `Notes.java`: notifications, apart from the one that shows sharing is on.
- `Store.java`: SQLite points, settings and daily count.
- `MainActivity.java`, `res/layout/main.xml`: both modes, each with a set-up and a status screen.
- `TrailView.java`, `PanelView.java`: the trail drawing and the dark status panel.
- `Region.java`: which map file covers which place. Pure Java, no Android imports.
- `Download.java`: the map download, run by Android's DownloadManager. The only code that goes online.
- `Maps.java`: unpacks and finds map files on the phone.
- `MapPanel.java`: the trail on an offline map, drawn with Mapsforge.
- `Here.java`: the follower's own position, never stored or sent.
- `app/src/enhanced/`: `SmsReceiver.java` and its permission, for the enhanced build only.
- Colours are in `res/values/colors.xml` and `res/values-night/colors.xml`.

`test/CodecTest.java`, `test/RegionTest.java`: tests that need no Android.

## Commands
```sh
# Tests
mkdir -p build/t && javac -d build/t app/src/main/java/com/rohanshah/towerping/{Point,Codec,Region}.java test/*.java && java -cp build/t CodecTest && java -cp build/t RegionTest

# App
./gradlew assembleDebug
adb install -r app/build/outputs/apk/enhanced/debug/app-enhanced-debug.apk
adb install -r app/build/outputs/apk/safer/debug/app-safer-debug.apk
```

## Rules
- The internet is only for downloading map files, in `Download.java`. Never send positions, phone numbers, codes or analytics over it. Sharing and following must work with no internet.
- Never send a real SMS from a test or script without asking me. Texts cost money.
- Always enforce the daily limit, and confirm the recipient before sharing starts.
- Always show how old a position is. Never word anything as "safe" or "live" without evidence.
- Never log full coordinates, phone numbers or pairing codes.
- If the message format changes, change the `TP2:` prefix, the PRD and the tests together.
- The safer build must never declare `RECEIVE_SMS`, `READ_SMS`, notification access or accessibility.
- Keep each message to one 160-character SMS using only GSM-7 characters.
- Prefer the Android SDK over new libraries. Ask before adding one.

## Environment
Building needs `dl.google.com`, `maven.google.com`, `repo.maven.apache.org` and `services.gradle.org`. Cloud sessions may block them. A local session can also install on a phone over USB.
