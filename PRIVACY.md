# Privacy policy for MHC TV-Home

MHC TV-Home is a launcher for Android TV (package `com.mhc_works.tvhome`). It has no account, no
analytics, no telemetry, no advertising and no server of its own. Nothing leaves the TV before you agree at first start. After you agree, online
pictures and channel logos are on until you switch them off in the launcher's settings. If you decline,
every online feature stays off.

Contact: tv-home@mhc-works.com

Last updated: 2026-11-27. Status: ready.

## What leaves the TV

Each request below is made only for the card or channel in focus, only after you agreed and while its feature is on, and goes
straight from your TV to the host named. Every host also sees your TV's IP address, as any web server does.
The app itself keeps no log of these requests.

| Host | What is sent | Why | Switched on by |
|---|---|---|---|
| `api.tvmaze.com` | the title of the card in focus | find a backdrop picture | online pictures (on after you agree) |
| `api.themoviedb.org` | the title of the card in focus, and your TMDB key | find a backdrop picture | online pictures with your own TMDB key |
| `image.tmdb.org` | the picture's path (no title) | download the backdrop | as above |
| `www.omdbapi.com` | the title of the card in focus, and your OMDb key | find ratings | ratings with your own OMDb key |
| `raw.githubusercontent.com` | the file name for the channel in focus, built from its name | download the channel logo | channel logos (on after you agree) |

The picture files named by TVmaze's answer are fetched from the image servers TVmaze names; they get no
more than your IP address and the file name.

Apps on your TV offer cards for the home screen (what to continue, what they recommend) and name a picture
for each card. Where that picture is a web address, the launcher downloads it from the server the app names;
that server gets your IP address and the address the app names, nothing else from the launcher. This too waits
for your agreement at first start. These pictures have no switch of their own. Every request is encrypted
(HTTPS): a card whose app names only an `http://` address gets no picture from the network.

Your own keys are typed by you, stay on the TV and are sent only to the host they belong to.
The hosts have their own policies; TVmaze, TMDB and OMDb are third parties, not part of this app.

## What stays on the TV

- The list of installed apps, to show your app rows.
- App usage statistics (with your permission), to order recent apps.
- Notifications (with your permission), to show what is playing now. They are not stored or sent.
- Key presses (with your permission for the key service), to open the app or panel you assigned.
- The name of the channel on the Live TV banner, where your TV's profile lets the app read it.
- Your settings and a cache of downloaded pictures.

None of this is sent anywhere. Clearing the app's data in Android's settings, or uninstalling, removes it.

## Children

The app does not know who watches and collects nothing about the viewer.

## Changes

A change to this policy is made in this file and shows in its history.

---

# Draft answers for the Play Console "Data safety" form

Not a legal review. The owner checks each line before submitting.

| Question | Draft answer |
|---|---|
| Does the app collect or share user data? | Collected: yes, by Google's definition (data leaves the device). Shared: yes, with the third parties below, only after the user agrees at first start. |
| Collected | Titles of programmes and the name of a channel leave the device to the third parties in the Shared row, only after consent, and are processed for that one request. Nothing reaches the developer: the app has no server. |
| Shared | Search text (titles of programmes and the name of a channel) goes to TVmaze, TMDB, OMDb and the channel logo source, to get pictures and ratings. Only after the user agrees at first start, only for the item in focus, only while the feature is on. After consent, pictures from TVmaze and channel logos are on and can be switched off; declining keeps every online feature off; TMDB and OMDb are asked only with the user's own key. IP address is seen by those hosts. Not used for advertising. |
| Encrypted in transit | Yes, every request is encrypted (HTTPS). A card picture whose app names only an `http://` address is not loaded. |
| Deletion | Nothing is stored on a developer server, so there is nothing to delete. The user clears the app's data or uninstalls. |
| Data used by the app and kept on the TV | Installed apps, usage statistics, notifications, key presses: processed on the device only, never transmitted. |
| Ads, analytics | None. |
