# TowerPing PRD (working name)

Share your live trail with family over plain SMS. No internet on either phone, just a cell tower.

## Problem
WhatsApp and Google Maps live location need mobile data. In hills and remote areas data often fails while SMS still gets through, and family is left with no news.

## Users
- **Sharer:** a trekker or traveller with an Android phone and a SIM that can send SMS.
- **Follower:** a family member at home. Android first, iPhone later.

## Promise
"Your family always has the latest possible update, and always knows how old it is." We never claim live tracking where there is no tower.

## Version 1: direct SMS, Android to Android
One app with two modes. No server and no account. The internet is used only to download maps; positions only ever leave by SMS.

**Set-up**
Before each mode is first used, ask for its permissions one at a time, with the reason. On the safer build, following needs none. If SMS is refused, show how to allow restricted settings, because Android blocks SMS for apps installed from a file.

**Share my location**
1. Shows a random 12-character pairing code, read aloud or typed on the other phone.
2. Enter the follower's number, minutes between texts (default 10) and daily text limit (default 90).
3. Confirm the number and possible SMS charges, then start.
4. Record the position every minute, including with the screen off. Use GPS, and fall back to the phone's own Wi-Fi and cell estimate when GPS is silent. Ignore anything less accurate than 100 m. Send the trail in one SMS per interval.
5. With no tower, save points and retry. After a long gap, thin the backlog to fit one SMS, keeping the first and newest points.
6. Remove points from the queue only once the network accepts the SMS.
7. Show whether the last text reached the other phone, using the operator's delivery report. Some operators never send one, so say "Not confirmed", never "failed", unless the operator reports a failure. Reaching the phone doesn't mean anyone has read it.
8. When the sharer turns sharing off, stop recording at once and send one last text that says so. Without signal, keep trying every minute until it goes out or they choose to stop without telling anyone. This text counts towards the daily limit; if the limit is reached, say that the family won't be told.
9. After a phone restart or app update, carry on sharing with the same person and settings if it was on. From Android 11 this needs location "All the time", which is optional. Without it, a notification says sharing has stopped, and opening the app carries on. Android runs none of this until the phone has been unlocked once.

**Follow someone**
1. Enter the pairing code.
2. Enhanced build: read incoming TowerPing texts and ignore all others. Safer build: the follower shares the text to TowerPing from their messages app, selects it and picks TowerPing, or copies it and taps Paste.
3. Show the trail, "last seen X min ago", coordinates and the sharer's battery.
4. Open the last position in a maps app.
5. Show how far the follower is from that position, and the follower's own dot on the map. Ask for location only when they tap "Show where I am". Use it only while the screen is open; never store or send it.

6. Enhanced build: notify when a new position arrives. Say when it was recorded, and never include coordinates, because it can show on a locked screen.
7. When the sharer has turned sharing off, say so beside the age of the last position.

**Offline map (follower only)**
1. After pairing, ask "Where are they going?" and suggest the map file for that place. The map depends on where the sharer is, not the follower. Skipping is always possible.
2. Download it inside the app, on Wi-Fi unless the follower chooses mobile data. It carries on in the background, resumes after a lost connection, then unpacks and opens by itself. A file from elsewhere can still be added by hand.
3. Draw the trail on whichever installed map covers the last position. If none does, name the file to get and keep showing the plain trail.
4. Never ask the sharer about maps.

Maps come from OpenAndroMaps (three files for India, height lines included, data from OpenStreetMap). Trekking paths can be missing, so the map gives context and is not for navigation. Always show the credit line on the map.

### Two builds
One app, one ID, one key, so either build can be installed over the other without pairing again. Both share in the same way, and both read each other's texts.

| | Safer | Enhanced |
|---|---|---|
| Following | Share or paste each text | Automatic, with a notification |
| `RECEIVE_SMS` | No | Yes |
| Play Protect in India, installed from a browser | Should not block it (not yet tested on a real phone) | Blocks it |

The safer build must never declare `RECEIVE_SMS`, `READ_SMS`, notification access or accessibility: those are what the block looks for. Sharing still needs `SEND_SMS` on both, which may need "Allow restricted settings".

### Battery
The sharing screen shows how much battery the phone has used since sharing started, and how many positions it recorded. This is the whole phone's use, not only the app's.

The app holds a wake lock for the whole share. It may not be needed, since Android wakes the app for each position. In a 3-minute emulator test both ways recorded a position every minute and sent the same texts, and leaving the lock out cut the time held awake from 188 to 62 seconds. An emulator never truly sleeps and has no real battery, so this doesn't settle it. To find out, compare two similar outings on the same phone, unplugged and with the screen off: one as normal, and one after pressing and holding "Phone battery used" in a debug build, which leaves the lock out from the next share. Remove the lock only if the second records about as many positions and uses less battery.

### Acceptance tests
- [ ] With mobile data and Wi-Fi off on both phones, the follower sees a new position.
- [ ] A 1-hour walk with the screen off records at least 50 points.
- [ ] After 15 minutes in airplane mode, the missed trail arrives once signal returns.
- [ ] A text made with a different code changes nothing.
- [ ] Sending stops at the daily limit and the screen says so.
- [ ] The age of the last position is always visible.
- [ ] The safer build installs from a browser in India with Play Protect on.
- [ ] Each build reads a text sent by the other.
- [ ] A new position shows a notification on the follower's phone (enhanced build).
- [ ] After turning sharing off, the follower's screen says so.
- [ ] After a restart and unlock, sharing carries on.
- [ ] The sharer sees when a text has reached the other phone.
- [ ] With no internet, the trail shows on an added map.
- [ ] A position outside the added maps names the file to get, and the trail stays visible.

## Message format
One SMS, 160 characters at most:

`TP2:` + base64( tag[8] + encrypted body )

- **Body:** battery (1 byte, with the top bit set when sharing was turned off), then time, latitude and longitude of the first point (4 bytes each), then time, latitude and longitude changes for each later point as zigzag varints.
- **Older version:** `TP1:` is the same without the turned-off bit, and is still read. Version 0.1 can't read `TP2:`, so update both phones.
- **Coordinates:** degrees x 100000, about 1.1 m.
- **Keys:** PBKDF2 from the pairing code. The tag is a truncated HMAC-SHA256 and also seeds AES-CTR, so forged or altered texts are rejected and the operator sees no coordinates.
- **Key storage:** making the key can take longer than the 10 seconds Android allows for handling a text, so it is made once at pairing and kept beside the code. Each text is also saved before it is read, so a text that is cut off is read later.
- **Capacity in simulation:** 10 one-minute walking points took 75 characters. One SMS held 26 points.

## Constraints
- SMS leaves from the sharer's own SIM and uses their plan. Many Indian plans allow about 100 a day.
- iPhone apps cannot send SMS silently or read the inbox. Receiving through a Shortcuts automation is an untested idea.
- Google Play lists "family or device locator" among the uses it will not approve for SMS permissions, so version 1 cannot count on a Play Store release. Publish on GitHub and F-Droid.
- Installing from a file meets two locks. On a real phone in India, Play Protect blocked the install, then Android refused the SMS permission until "Allow restricted settings" was used.
- OpenAndroMaps files are CC BY-NC-ND 4.0. They may be used in commercial apps, but not charged for. Mapsforge, which draws them, is LGPL 3.
- Newer Android versions may need "Allow restricted settings" before a sideloaded app can use SMS.
- Some phone makers kill background apps. Battery settings may need changing.

## Not in version 1
Server, web link, iPhone app, Bluetooth or LoRa mesh, satellite, SOS button.

## Later
1. Map files for countries other than India. Any OpenAndroMaps file can already be added by hand.
2. Overdue alert on the follower's phone.
3. Signal logging, to build a map of dead zones.
4. **"Is this silence normal?"** Predict where the sharer is and when they should reconnect, always as a range. This is the feature that could set us apart.
5. Web link for iPhone families, through a receiving number and a small server.

## Safety
This is a prototype and not a rescue tool. Texts can be late or lost. Never show a position without its age, and never tell a family that someone is safe.

## Open questions
- Do Jio, Airtel, Vi and BSNL deliver these texts reliably, or flag them as spam?
- How much battery does a full day use, especially in the cold?
- Which phones do the first testers have?
