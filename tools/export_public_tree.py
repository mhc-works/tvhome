#!/usr/bin/env python3
"""Write the state of main, without .git, into an empty folder; check it; print its checksum.

    export_public_tree.py <empty folder> [--ref origin/main] [--repo <repo>] [--skip-checks]

The folder becomes the first commit of the public repository. It gets only what git tracks in the ref
(`git archive`; an `export-ignore` in .gitattributes would drop files, and there is none), never the working
folder: ignored and untracked local files stay behind. A target that is not
empty is refused and left untouched. A failed extraction empties the target again, so a rerun can use it.
The ref is printed as the commit it resolves to: run `git fetch origin` first, or the default origin/main may be
stale.

The checksum is sha256 over the sorted paths, the exec bit and the bytes of every file in the exported folder.
launcher/check.sh runs in a scratch copy of the export, so its build outputs (launcher/app/build, .gradle,
__pycache__) never reach the folder. Several Python tests ask git what is tracked, so the copy gets a throwaway
`git init` and commit (only there; there is no origin/main, so check.sh always builds). The release build is
signed with the TVHOME_* variables of docs/release-signing.md if they are set in the environment (keystore paths
absolute: the build runs in the copy), else with a throwaway key; launcher/local.properties is ignored by git,
so it is never in the copy.

Prints the checksum on stdout, alone; everything else, the output of check.sh too, goes to stderr.
Exit status: that of launcher/check.sh (0 passed); 1 for a refused target or a failed extraction.
"""
import argparse
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ENVIRONMENT_WITHOUT_GIT_VARIABLES = {name: value for name, value in os.environ.items() if not name.startswith("GIT_")}
GIT_TIMEOUT_SECONDS = 300


def export_tree(repo, ref, target):
    """Extract the files git tracks in `ref` of `repo` into `target`, which must be an empty folder."""
    target = Path(target)
    if not target.exists():
        raise SystemExit(f"export_public_tree: {target} does not exist; nothing was written")
    if not target.is_dir():
        raise SystemExit(f"export_public_tree: {target} is not a folder; nothing was written")
    if any(target.iterdir()):
        raise SystemExit(f"export_public_tree: {target} is not an empty folder; nothing was written")
    rev_parse_result = subprocess.run(["git", "-C", str(repo), "rev-parse", "--verify", f"{ref}^{{commit}}"],
                                      env=ENVIRONMENT_WITHOUT_GIT_VARIABLES, capture_output=True, text=True,
                                      timeout=GIT_TIMEOUT_SECONDS)
    if rev_parse_result.returncode:
        raise SystemExit(f"export_public_tree: {ref} is not a commit in {repo}; nothing was written")
    commit = rev_parse_result.stdout.strip()
    print(f"export_public_tree: exporting {commit} ({ref})", file=sys.stderr)
    try:
        # shortcut: the whole archive is held in memory (a few MB today); stream git archive into tar if the tree
        # outgrows the RAM of the machine that exports.
        archive = subprocess.run(["git", "-C", str(repo), "archive", "--format=tar", commit], check=True,
                                 env=ENVIRONMENT_WITHOUT_GIT_VARIABLES, capture_output=True,
                                 timeout=GIT_TIMEOUT_SECONDS).stdout
        subprocess.run(["tar", "-x", "-C", str(target)], input=archive, check=True, capture_output=True,
                       timeout=GIT_TIMEOUT_SECONDS)
    except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as error:
        for entry in target.iterdir():  # the target was empty before: remove only what the extraction wrote
            if entry.is_dir() and not entry.is_symlink():
                shutil.rmtree(entry)
            else:
                entry.unlink()
        raise SystemExit(f"export_public_tree: extracting {commit} failed ({error}); the target is empty again")


def tree_checksum(folder):
    """sha256 over the sorted relative paths, the exec bit and the bytes of every file under `folder`."""
    folder = Path(folder)
    digest = hashlib.sha256()
    for path in sorted(entry for entry in folder.rglob("*") if entry.is_file() or entry.is_symlink()):
        file_bytes = os.readlink(path).encode() if path.is_symlink() else path.read_bytes()
        executable = b"x" if path.lstat().st_mode & 0o111 and not path.is_symlink() else b"-"
        name = path.relative_to(folder).as_posix().encode()
        digest.update(b"%d:%s%s%d:" % (len(name), name, executable, len(file_bytes)) + file_bytes)
    return digest.hexdigest()


def run_checks(exported_folder):
    """Run launcher/check.sh in a scratch copy of the export and return its exit code."""
    with tempfile.TemporaryDirectory(prefix="export-checks-") as scratch:
        scratch_copy_folder = Path(scratch) / "tree"
        shutil.copytree(exported_folder, scratch_copy_folder, symlinks=True)
        # The user's global git config (signing, hooks) must not decide whether the throwaway commit works.
        isolated_git_options = ["-c", "commit.gpgsign=false", "-c", "core.hooksPath=/dev/null",
                                "-c", "user.name=export", "-c", "user.email=export@example.com"]
        for git_arguments in (["init", "-q"], ["add", "-A"], ["commit", "-q", "-m", "export"]):
            subprocess.run(["git", *isolated_git_options, *git_arguments], cwd=scratch_copy_folder, check=True,
                           env=ENVIRONMENT_WITHOUT_GIT_VARIABLES, capture_output=True, timeout=GIT_TIMEOUT_SECONDS)
        # shortcut: no timeout, a full Gradle build and the tests take as long as they take; add one if a hung build
        # ever blocks an export. stdout goes to stderr: the checksum stays alone on stdout.
        return subprocess.run([str(scratch_copy_folder / "launcher" / "check.sh")], cwd=scratch_copy_folder,
                              env=ENVIRONMENT_WITHOUT_GIT_VARIABLES, stdout=sys.stderr).returncode


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("target", help="an empty folder")
    parser.add_argument("--ref", default="origin/main")
    parser.add_argument("--repo", default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--skip-checks", action="store_true", help="export and checksum only (the tests use this)")
    args = parser.parse_args(argv)

    export_tree(args.repo, args.ref, args.target)
    checksum = tree_checksum(args.target)
    exit_code = 0 if args.skip_checks else run_checks(args.target)
    print(checksum)
    return exit_code


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
