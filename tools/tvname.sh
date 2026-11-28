# Sourced first by every script that talks to a TV:   . "$(dirname "$0")/tvname.sh"
# A leading `--tv <name>` is taken off the arguments and names a TV in tvs/ (tvs/README.md): TV_HOST becomes the
# tv_host of tvs/<name>/config.json, whatever TV_HOST held before, so a stale one cannot send the call to another
# TV. Without the switch, TV=<name> in the environment does the same when TV_HOST is not set; with both set and
# naming different TVs, tv.py stops the call. Stops with a message, before any connection, for a name with no file
# or no address.
_tvdir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && { pwd -W 2>/dev/null || pwd; })"
if [ "${1:-}" = --tv ]; then
  [ -n "${2:-}" ] || { echo "--tv needs the name of a TV in tvs/ (see tvs/README.md)" >&2; exit 2; }
  export TV="$2"
  unset TV_HOST
  shift 2
fi
if [ -n "${TV:-}" ] && [ -z "${TV_HOST:-}" ]; then
  _py="$_tvdir/venv/bin/python"
  [ -x "$_py" ] || _py="$_tvdir/venv/Scripts/python.exe"
  [ -x "$_py" ] || _py=python3
  TV_HOST="$("$_py" -I "$_tvdir/tvtarget.py")" || exit 1
  export TV_HOST
  unset _py
fi
unset _tvdir
