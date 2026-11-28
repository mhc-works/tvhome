# Workflow: Add or fix a launcher translation

**When to use this:** a string is missing in German, or a language is asked for.

The launcher ships English (`values/`) and German (`values-de/`) only. The owner can check
those two. Text in a language nobody here can read, above all a text someone agrees to, is not shipped.
`tests/test_locales_registered.py` fails on any other language folder.

## A new or changed string

1. Put it in `launcher/app/src/main/res/values/strings.xml`, and its German text in `values-de/strings.xml`
   in the same change (`tests/test_german_strings.py` fails without it). Keep placeholders (`%1$s`, `%d`) and
   XML escapes intact. A name that reads the same in German goes on that test's `SAME_IN_GERMAN` list.
2. Removing a string means removing it from `values/` and `values-de/`.
3. Check the size gate before you push: the release APK stays under 655,360 B (640 KB),
   `launcher/app/build/outputs/apk/release/app-release.apk`, measured with `stat -c %s` on Linux or `stat -f %z` on macOS.

## A third language

It comes back only with someone who can check it, and as a ticket first. Then:

- `values-<qualifier>/strings.xml` with every string that is not `translatable="false"`. The qualifier is
  `de` for a language, `zh-rCN` for a language with a region, `b+sr+Latn` for one with a script.
- Add the locale to `launcher/app/src/main/res/xml/locales_config.xml` (Android 13+ offers only listed
  locales), to `resourceConfigurations` in `launcher/app/build.gradle` (the build drops every other
  language, also from dependencies), to `NAMES` in `tests/test_locales_registered.py` and to the README.
- Give it a test like `tests/test_german_strings.py`, so a new string cannot ship without it.
- A font without glyphs for the language needs a `fonts.xml`. The launcher has no right-to-left code, so a
  right-to-left language would need that code written again, with the ticket.
- Try it on a TV: `tools/tv.py 'cmd locale set-app-locales com.mhc_works.tvhome --locales <tag>'`, a screenshot
   in `shots/`.

Then run the tests: `python3 -m unittest discover -s tests -v`.
