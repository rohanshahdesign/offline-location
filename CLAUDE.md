# TowerPing

Android app that shares a location trail over SMS, with no internet. Read `PRD.md` before changing behaviour.

## Current state
The app builds with `./gradlew assembleDebug`. It has been run on two Android 10 emulators with simulated GPS and SMS, but **never on a real phone or a real network**. Next:
1. Install on two Android phones with working SIMs and send one location.
2. Work through the acceptance tests in `PRD.md`.

## Layout
`app/src/main/java/com/rohanshah/towerping/`
- `Codec.java`, `Point.java`: message format. Pure Java, no Android imports.
- `ShareService.java`: foreground service for GPS, queue and sending.
- `SentReceiver.java`: clears the queue after the network accepts a text.
- `SmsReceiver.java`: decodes incoming texts.
- `Store.java`: SQLite points, settings and daily count.
- `MainActivity.java`, `res/layout/main.xml`: both modes, each with a set-up and a status screen.
- `TrailView.java`, `PanelView.java`: the trail drawing and the dark status panel.
- Colours are in `res/values/colors.xml` and `res/values-night/colors.xml`.

`test/CodecTest.java`: codec tests, no Android needed.

## Commands
```sh
# Codec tests
mkdir -p build/t && javac -d build/t app/src/main/java/com/rohanshah/towerping/{Point,Codec}.java test/CodecTest.java && java -cp build/t CodecTest

# App
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Rules
- Don't add the INTERNET permission in version 1.
- Never send a real SMS from a test or script without asking me. Texts cost money.
- Always enforce the daily limit, and confirm the recipient before sharing starts.
- Always show how old a position is. Never word anything as "safe" or "live" without evidence.
- Never log full coordinates, phone numbers or pairing codes.
- If the message format changes, change the `TP1:` prefix, the PRD and the tests together.
- Keep each message to one 160-character SMS using only GSM-7 characters.
- Prefer the Android SDK over new libraries. Ask before adding one.

## Environment
Building needs `dl.google.com`, `maven.google.com`, `repo.maven.apache.org` and `services.gradle.org`. Cloud sessions may block them. A local session can also install on a phone over USB.
