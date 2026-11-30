# Workflow: Add an off-by-default launcher switch

**When to use this:** a launcher behaviour or look that existing config keys can't carry.

The core takes a switch only if it changes nothing until a theme or `config.xml` turns it on:

1. Add the key to `launcher/app/src/main/res/values/config.xml` with a comment that says what it does and
   that a theme can set it, defaulting to off (`false`, `0` or the current behaviour).
2. Add its entry to `launcher/app/src/main/java/com/mhc_works/tvhome/ConfigKeys.java` the way `show_stats` is
   added (its `config.xml` resource, default, bounds, the Schichten it is allowed in, and `BACKED_UP` or
   `SENDS_ONLINE` where they fit), and read it with `cfg.get(ConfigKeys.SHOW_STATS)`; `ConfigKeysFilesTest`
   fails until the entry, `config.xml` and the Keys table agree. A feature that sends online is `SENDS_ONLINE`,
   so Decline in the Online-Zustimmung turns it off.
3. Add a row to the Keys table in `themes/README.md`, and the key's screenshot row in `docs/switches.md`
   (`docs/switches/<key>.jpg`, from a real TV with the key on: 16:9, under 300 KB, personal things blurred);
   `tests/test_switches.py` refuses a Keys row without one, so the two go in the same pull request.
4. If it adds a row to Launcher settings, put its strings in `launcher/app/src/main/res/values/strings.xml`
   and `values-de/strings.xml`.
5. With the key off, nothing new runs: no receiver, no service, no write, no permission grant in the install
   script.
6. Add a JVM unit test under `launcher/app/src/test/java/com/mhc_works/tvhome/` for any logic that can be tested
   without a TV.
7. Keep it small: a switch should cost a few hundred bytes to about 1 KB of APK. Build and check the size
   gate; the gate is hard.
8. Verify on a real TV with the switch on and off, D-pad from every edge, and attach screenshots.
9. If you can, run the regression check in [`perf-ab.md`](perf-ab.md) with the
   switch on: a baseline before you start, your build after, and the numbers in the PR. It's optional, but welcome.

A row that is on by default is the exception: it needs an ADR in `docs/adr/` first (see `0004-merkliste-row-on-by-default.md`: it stays invisible and costs nothing until the viewer uses it).

Anything TV-specific goes in `config.xml` or a theme, not in code. A bug fix that corrects wrong behaviour needs
no switch. No new dependencies in `launcher/app/build.gradle` without an issue first.

Then run the tests: `python3 -m unittest discover -s tests -v`.
