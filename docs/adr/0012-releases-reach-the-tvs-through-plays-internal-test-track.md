# Releases reach the TVs through Play's internal test track

A new launcher version used to reach the two TVs (Philips TA5, PEAQ) by hand: turn on network debugging on the TV, build with the app signing key, install over ADB, push the profile, check the screen, close the port. ADR 0005 already named the Play Store's internal test as the way; this one fixes it as the only way for a release.

Decisions:
- A release is uploaded to Google Play's internal test track. Both TVs are signed in with a tester account, so Play updates the launcher on them while they are idle. Nothing reaches a TV over ADB for an update.
- Play App Signing uses the app signing key that already signs the installed launcher, so a Play update installs over it. CI signs the bundle with the upload key only; the app signing key never leaves the owner.
- The device profile lives in the app's external files folder, which an update keeps. It is pushed when a TV is set up or when its profile changes, not after every install.
- A local build over ADB stays possible for debugging; its version name ends in `-local` and it keeps the newest release's version code, so the next Play release still updates that TV (`tools/release.py next-version --local`).
- The Play Console is set up once by hand, along `docs/release-signing.md`, "One-time Play Console setup". Google does not allow that setup through an API.

Rejected alternatives:
- **ADB from a home runner** (a machine at home that installs over the LAN after a release). It needs a permanent runner with a key to the TVs and ADB left open on the network, and it fails whenever a TV is asleep or in use. It also keeps the manual steps this decision removes.
- **Both** (Play and ADB). Two ways to the same TV drift apart: a TV updated over ADB with a version code Play does not know, or the reverse, makes Play skip or reject an update. Two paths also double what can fail and what must be documented.

Consequences:
- The first upload must use the CalVer version scheme from the start: Play rejects a version code below the highest it knows.
- A release needs the Play review of the internal track once (store listing, data safety, accessibility declaration); the texts are ready in `docs/release-signing.md` and `PRIVACY.md`.
- A real-TV check stays for changes to device code only (PRs labelled `needs-tv`); this narrows ADR 0005's "launcher changes checked on a real TV", since a launcher that starts on the emulator may still fail on a remote or a Live TV app.
- The secrets of the GitHub environment `release` hold the upload key and the Play service account, never the app signing key.
