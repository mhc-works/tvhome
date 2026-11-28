# The top bar shows "Wi-Fi", not the network name

Reading the network name (`WifiInfo.getSSID()`) needs the same permissions as Wi-Fi scan results, which include a location right; without them Android returns "<unknown ssid>". The launcher declared `ACCESS_FINE_LOCATION` but never asked for it: only `pm grant` over ADB gave it. A Play Store install has no ADB, so the name would always have been missing, and a precise-location permission in the manifest would only invite a question from the store review.

Options: (a) keep the network name: declare `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION`, ask for them at run time, and show the name; (b) drop the name and show "Wi-Fi" with the signal strength.

Decision: option (b). The name goes, the bar shows "Wi-Fi" with the signal strength, and the launcher asks for no location right.

- `ACCESS_FINE_LOCATION` is gone from the manifest; `tests/test_no_secure_settings_write.py` checks that no location permission returns.
- `Netzwerkstatus` carries no name; the install scripts no longer `pm grant` it.
- The decision can be reversed: option (a) stays possible as a later change.
- Sources: Google Play, location permissions help page, https://support.google.com/googleplay/android-developer/answer/9799150 (ask for the narrowest access a feature needs); Android `WifiInfo`, https://developer.android.com/reference/android/net/wifi/WifiInfo (`getSSID()` needs the scan-result permissions).
