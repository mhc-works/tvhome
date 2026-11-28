# Coding standards

Read during review (the `code-review` skill), not while implementing. Only judgement calls live here: lint,
the unit tests and the size gate already check the rest (see `AGENTS.md`, "Before a change is done").

## Launcher (Java)

- **Off means identical.** A feature that is off by default (a theme key, a switch) leaves everything else as it was:
  the same requests, the same index and cache keys, the same entries written. A sentence in an issue such as
  "without a key nothing changes" is checked against the default path before the PR opens.
  Here (one owner, two TVs) a default may change without a switch or an ADR (AGENTS.md, "Defaults may
  change"), and a string may stay English-only when the PR says so; a reviewer does not flag either.
- **A cached "nothing found" carries its rule version.** A miss kept for days under a key built by matching rules
  (names to files, titles to ids) puts the rules' version in the key, so a better rule is not blocked by the
  old miss.
- **Decisions are pure.** What to ask, what to remember and what counts as a match is a function in a `*Pick`
  class with a unit test; the class that holds a `Context` does the I/O and calls it.
- **A record is a type.** `{url, width}` or `{type, id, path}` is a small named class, never a `String[]` read by
  position.
- **No wrapper only a test calls.** Test the real function; delete the thin overload that exists for the test.
- **Match the neighbours.** Comments are Javadoc of one or two sentences, imports follow the file's order
  (`android`, `org`, `java`), names come from `GLOSSARY.md`. `launcher/check.sh` fails a Java line over 120.
- **A setting Settings writes replaces the whole config.xml value.** The overlay in `user_settings.json` takes
  a list or array as a whole (`UserSettings`), so a page that edits one entry writes back every entry config.xml
  ships, and an entry config.xml ships is changed back, never removed (`KeyMappings.reset`).
- **A new string goes to English and German.** `values/` and `values-de/` in the same change; a third language
  comes back only with someone who can check it (`docs/workflows/translation.md`).
- **A new network host says so.** The Settings hint names it and what is sent; the attribution notice the host
  asks for is visible on the TV, and a decision of this weight gets an ADR.

## Scope

- **A removal changes nothing that stays.** A ticket that takes code out leaves the behaviour of what remains as
  it was. A mechanism built to replace the removed one is a new feature: the PR names it under its own heading
  and the owner has said yes, or it goes into its own ticket.

## Docs and tests

- A doc that states a number (a size gate, a count) names the file that holds it instead of copying it.
- A test goes red for a reason the PR can fix. A red test that is expected carries `skip` with the issue that
  will fix it, never a bare `skip`.
