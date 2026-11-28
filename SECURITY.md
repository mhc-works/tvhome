# Security

MHC TV-Home runs as the home screen of a TV and talks to it over ADB when you install it, so a security
bug here can reach people's living rooms. Please report anything you find privately, not in a public
issue.

## How to report

Use GitHub's private vulnerability reporting of [mhc-works/tvhome](https://github.com/mhc-works/tvhome):
open the repository's Security tab and choose **Report a vulnerability**. Only the maintainers see the
report.

Please include what is affected (the launcher, a tool in `tools/`), the steps to reproduce it, and what
an attacker could do with it.

## What counts

- The launcher (`com.mhc_works.tvhome`) doing something it should not: reaching the network beyond its
  artwork and score requests, exposing data to other apps, or being made to open something it should not.
- The tools (`tools/tv.py`, `disable.sh`, `restore.sh`, `theme.sh`, `recovery.py`) running commands on a
  device or computer they were not pointed at, or mishandling paths and input.
- A change that leaves a TV that `tools/restore.sh` cannot restore.
- Anything in a pull request that runs code on a contributor's or maintainer's machine.

ADB itself is powerful by design. Turning on USB or network debugging lets any computer on your network
ask to connect, and the TV asks you to allow it. Turn debugging off when you are done.

## What happens next

You get a reply within a few days. Fixes go into `main` with credit to you, unless you would rather stay
anonymous. Please give a fix a reasonable chance to ship before you publish details.
