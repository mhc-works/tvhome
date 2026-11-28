# No "Add accessory" tile, no BLUETOOTH_CONNECT

The Quick settings panel had a tile "Add accessory" that opened the TV's accessories page, and the launcher declared `BLUETOOTH_CONNECT` for it.

Measured on the Philips TA5 (Android 14, build `UKN2.241117.001`):

- The accessories overview ("Remotes & accessories") is a settings slice. The activity that shows it requires `WRITE_SECURE_SETTINGS`, which an ordinary app does not hold.
- The only page open to an app is the pairing search (`com.google.android.intent.action.CONNECT_INPUT`), and it asks for `BLUETOOTH_CONNECT`.

Options: (a) keep the tile and open only the pairing search; (b) drop the tile and the right.

Decision: option (b). A tile that opens only the search gives the viewer little, and the right would need an explanation in the Play Store review. The viewer reaches the overview through the Settings tile.

- The tile, its slice target, `Accessories`, its text and the `<queries>` entry for `android.settings.SLICE_SETTINGS` are gone.
- `tests/test_no_secure_settings_write.py` checks that the manifest does not ask for `BLUETOOTH_CONNECT` and that no Java source requests it.
- The decision can be reversed: option (a) stays possible as a later change.
