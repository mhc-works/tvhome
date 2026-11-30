# Workflow: Remove a row from Launcher settings

**When to use this:** a setting steers nothing any more, or the TV has its own for it.

Check each place the row leaves traces; `launcher/check.sh` finds only some of them:

1. The row and its page code in `SettingsActivity.java`, and its entry in `PAGES`, `PAGE_TITLES` and `PAGE_ICONS` if it is a whole page.
2. A theme key the row set: its row in `themes/README.md` and `docs/switches.md`, and its screenshot.
3. The class and the call that only the setting used (grep its key and class name), with their unit tests.
4. Every string it owned, in `values/` and `values-de/`. Lint does not fail on a leftover string.
5. Its entry in `ConfigKeys.java`, once nothing reads it; an old backup that holds the key still imports and
   skips it, and a stored value nothing reads is harmless.
6. Sentences that name it: `README.md`, `themes/README.md`, `docs/`, and the strings
   that list what Reset and Export cover (`settings_reset_hint`, `settings_export_hint`).
7. `tests/test_launcher_settings_rows.py` reads the page list from the code: change its row count when the
   number of pages changes.
8. A hidden-item list: if the row was the only way to bring a title back, give that title a new way first.
9. Look at the pages on the TV (`tv-deploy`, with `--guard`): the page that lost the row must not be empty.

Then run `launcher/check.sh`; its exit code is the answer.
