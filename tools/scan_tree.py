#!/usr/bin/env python3
"""Search the files git tracks for private values before they are published.

    scan_tree.py [folder]       default: the repository this script lives in

Looks for IPv4 addresses (not the placeholders 192.168.1.x, 192.0.2.x, 127.0.0.1, 0.0.0.0), MAC addresses, mail
addresses (not example.com or noreply), home paths (/home/<name>, /Users/<name>), private key blocks and
`*_api_key` assignments with a value, and keystore files (`*.jks`, `*.keystore`, `*.p12`, by name).
A finding prints `file:line: pattern`, never the matched value.
In a git work tree only tracked files are read; a folder without .git (an export) is read whole. Files
with a NUL byte count as binary and are skipped.

Exit status: 0 nothing found, 1 findings.
"""
import os
import re
import subprocess
import sys
from pathlib import Path

# Each entry: pattern name -> a regex, and a function that says whether a match is a harmless placeholder.
OCTET = r"(?:25[0-5]|2[0-4]\d|1?\d?\d)"
PATTERNS = {
    "ipv4": (re.compile(rf"(?<![\w.])(?:{OCTET}\.){{3}}{OCTET}(?![\w]|\.\d)"),
             lambda m: m in ("127.0.0.1", "0.0.0.0") or m.startswith(("192.168.1.", "192.0.2."))),
    "mac": (re.compile(r"(?<![0-9A-Fa-f:-])(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}(?![0-9A-Fa-f:-])"),
            lambda m: m.replace(":", "").replace("-", "").strip("0") == ""),
    "email": (re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+"),
              lambda m: m.lower().startswith("noreply@")
              or m.lower().endswith(("noreply.github.com", "@example.com", ".example.com"))),
    "home-path": (re.compile(r"/(?:home|Users)/[A-Za-z0-9][A-Za-z0-9._-]*"), lambda m: False),
    "private-key": (re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----"), lambda m: False),
    "api-key": (re.compile(r"\w*_api_key\w*[\"']?\s*[=:>]\s*[\"']?[A-Za-z0-9_-]{6,}(?![\w-]*[(.])", re.I),
                lambda m: False),   # a value, not code: `key = readKey()` and `key = config.x` are not flagged
}

KEYSTORE_SUFFIXES = (".jks", ".keystore", ".p12")

# shortcut: an exception covers a whole file for one pattern, not a line; narrow it if a real value ever hides there.
# (file, pattern) -> why the match is harmless.
EXCEPTIONS = {
    ("PRIVACY.md", "email"): "the contact address the published policy must name; a test allows exactly one",
    ("docs/TROUBLESHOOTING.md", "ipv4"): "firmware and Fire OS build numbers, and a fake-IP range in CIDR form",
    ("tests/test_adb_key_permissions.py", "private-key"): "writes a stub key file ('stub' body) into a temp dir",
    ("tests/test_ps1_invocations.py", "ipv4"): "a dummy host in command-line fixtures",
}

# Inside a git hook (the pre-push gate) GIT_DIR and friends name the calling repository; without them git looks
# at the folder it is run in, which is the one to scan.
GIT_ENV = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}


def scan(root, exceptions=EXCEPTIONS):
    """Return [(file, line, pattern)] for every tracked text file under root."""
    root = Path(root)
    if (root / ".git").exists():
        names = subprocess.run(["git", "ls-files", "-z"], cwd=root, check=True, env=GIT_ENV,
                               capture_output=True).stdout.decode().split("\0")
    else:   # an exported tree has no history and holds only what git knew: every file counts
        names = sorted(p.relative_to(root).as_posix() for p in root.rglob("*") if p.is_file())
    found = []
    for name in filter(None, names):
        path = root / name
        if not path.is_file():
            continue
        if name.lower().endswith(KEYSTORE_SUFFIXES):   # a signing key is binary: the name is the only tell
            found.append((name, 1, "keystore-file"))
            continue
        data = path.read_bytes()
        if b"\0" in data:   # binary; a text file with a stray byte is still read
            continue
        text = data.decode("utf-8", "replace")
        for number, line in enumerate(text.splitlines(), 1):
            for pattern, (regex, placeholder) in PATTERNS.items():
                if (name, pattern) in exceptions:
                    continue
                if any(not placeholder(m.group()) for m in regex.finditer(line)):
                    found.append((name, number, pattern))
    return found


def main(argv):
    root = Path(argv[1]) if len(argv) > 1 else Path(__file__).resolve().parent.parent
    found = scan(root)
    for name, number, pattern in found:
        print(f"{name}:{number}: {pattern}")
    if found:
        print(f"scan_tree: {len(found)} finding(s); values are not printed", file=sys.stderr)
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
