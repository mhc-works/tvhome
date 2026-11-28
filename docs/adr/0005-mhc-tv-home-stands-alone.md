# MHC TV-Home stands alone, apart from Clean Your TV

This project started as a private fork of Clean Your TV (Gathin23/cleanyourtv) for one TV. It becomes its own project, MHC TV-Home, in a new public repository `mhc-works/tvhome` without the history of the old private repository, with the package name `com.mhc_works.tvhome` everywhere: application id, namespace, Java packages, tools and docs. We chose the full rename over setting only the application id, because the project is ours now and one name in the code is worth more than commits from Clean Your TV applying cleanly. The price is that the regular sync ends: a fix from Clean Your TV is taken over by hand when we want it, and nothing is sent back.

A second TV and delivery through the Play Store's internal test drove this. One Play Store build serves every TV, so a per-TV `config.xml` no longer works.

Decisions:
- The licence is AGPL-3.0-or-later. `NOTICE`, the README and the info screen name Clean Your TV as the project this one started from, and `NOTICE` keeps its MIT text and copyright line for the parts taken over.
- Only our own parts move: the launcher, the tools and tests we use, `GLOSSARY.md`, `docs/adr/`, the agent docs, and the lists of our own TVs. The lists of other people's TVs, the press list, the showcase, `PROMPT.md`, the translated READMEs and the maintainer bot stay behind. The launcher's languages stay.
- What a TV needs is found in this order: `config.xml` holds neutral defaults, the home screen detects what it can, a Geräteprofil shipped in the app and picked by the TV's model name comes on top, then a pushed theme, then the viewer's choices on the TV. A Geräteprofil is a `config.json` with the keys themes already use.
- GitHub Actions run the tests on every pull request, and a tag builds the signed bundle and uploads it to the internal test. Clean Your TV's rule against a workflow that publishes releases does not apply here.
- The technical limits stay: APK under 640 KB, `minSdk` 26, no new dependency without a ticket, network only for pictures and scores, no uninstalling in a list, no identifiers or addresses in the repository, launcher changes checked on a real TV.
- Agents work by the ponytail rules at level full: the smallest complete change.
- The old private repository is no longer developed once the move is done.
