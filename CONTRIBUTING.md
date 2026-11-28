# Contributing

Contributions are welcome as pull requests to [mhc-works/tvhome](https://github.com/mhc-works/tvhome).
Every change reaches `main` through a pull request, never by a direct push.

## Before you start

- [AGENTS.md](AGENTS.md) has the rules: the technical limits (APK under 640 KB, `minSdk` 26, network
  only for artwork and scores, no new dependency without an issue), what never goes into the tree (IP
  addresses, Wi-Fi names, emails, serial numbers, keys), and how a launcher change is checked on a real
  TV. Read it before you open a pull request; it is written for people and for coding agents.
- Words used in the code and the issues are defined in [GLOSSARY.md](GLOSSARY.md); decisions are in
  [docs/adr/](docs/adr/).
- Run `launcher/check.sh` and fix what it reports. Say in the pull request which TV and Android version
  you tested on.

## Sign-off (DCO)

You confirm each contribution with the [Developer Certificate of Origin](https://developercertificate.org/):
you wrote the change or have the right to submit it under this project's licence, AGPL-3.0-or-later.
Say so on every commit by adding a sign-off line, which `git commit -s` writes for you:

```
Signed-off-by: Your Name <you@example.com>
```

A pull request with a commit that lacks it is asked to add it before it is merged.

## Licence

Your contribution is licensed under the [AGPL-3.0-or-later](LICENSE) like the rest of the project. The
attribution in [NOTICE](NOTICE) stays.

## Security and conduct

Report vulnerabilities privately, as [SECURITY.md](SECURITY.md) says. Everyone who takes part follows
the [code of conduct](CODE_OF_CONDUCT.md).
