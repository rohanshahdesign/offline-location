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
Before each mode is first used, ask for its permissions one at a time, with the reason. If SMS is refused, show how to allow restricted settings, because Android blocks SMS for apps installed from a file.

**Share my location**
1. Shows a random 12-character pairing code, read aloud or typed on the other phone.
2. Enter the follower's number, minutes between texts (default 10) and daily text limit (default 90).
3. Confirm the number and possible SMS charges, then start.
4. Record the position every minute, including with the screen off. Use GPS, and fall back to the phone's own Wi-Fi and cell estimate when GPS is silent. Ignore anything less accurate than 100 m. Send the trail in one SMS per interval.
5. With no tower, save points and retry. After a long gap, thin the backlog to fit one SMS, keeping the first and newest points.
6. Remove points from the queue only once the network accepts the SMS.

**Follow someone**
1. Enter the pairing code.
2. Read incoming TowerPing texts and ignore all others.
3. Show the trail, "last seen X min ago", coordinates and the sharer's battery.
4. Open the last position in a maps app.
5. Show how far the follower is from that position, and the follower's own dot on the map. Ask for location only when they tap "Show where I am". Use it only while the screen is open; never store or send it.

**Offline map (follower only)**
1. After pairing, ask "Where are they going?" and suggest the map file for that place. The map depends on where the sharer is, not the follower. Skipping is always possible.
2. Download it inside the app, on Wi-Fi unless the follower chooses mobile data. It carries on in the background, resumes after a lost connection, then unpacks and opens by itself. A file from elsewhere can still be added by hand.
3. Draw the trail on whichever installed map covers the last position. If none does, name the file to get and keep showing the plain trail.
4. Never ask the sharer about maps.

Maps come from OpenAndroMaps (three files for India, height lines included, data from OpenStreetMap). Trekking paths can be missing, so the map gives context and is not for navigation. Always show the credit line on the map.

### Acceptance tests
- [ ] With mobile data and Wi-Fi off on both phones, the follower sees a new position.
- [ ] A 1-hour walk with the screen off records at least 50 points.
- [ ] After 15 minutes in airplane mode, the missed trail arrives once signal returns.
- [ ] A text made with a different code changes nothing.
- [ ] Sending stops at the daily limit and the screen says so.
- [ ] The age of the last position is always visible.
- [ ] With no internet, the trail shows on an added map.
- [ ] A position outside the added maps names the file to get, and the trail stays visible.

## Message format
One SMS, 160 characters at most:

`TP1:` + base64( tag[8] + encrypted body )

- **Body:** battery (1 byte), then time, latitude and longitude of the first point (4 bytes each), then time, latitude and longitude changes for each later point as zigzag varints.
- **Coordinates:** degrees x 100000, about 1.1 m.
- **Keys:** PBKDF2 from the pairing code. The tag is a truncated HMAC-SHA256 and also seeds AES-CTR, so forged or altered texts are rejected and the operator sees no coordinates.
- **Capacity in simulation:** 10 one-minute walking points took 75 characters. One SMS held 26 points.

## Constraints
- SMS leaves from the sharer's own SIM and uses their plan. Many Indian plans allow about 100 a day.
- iPhone apps cannot send SMS silently or read the inbox. Receiving through a Shortcuts automation is an untested idea.
- Google Play lists "family or device locator" among the uses it will not approve for SMS permissions, so version 1 cannot count on a Play Store release. Share the APK directly.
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
