# Source this, do not run it. For each signing key pair (app signing, upload) that is not configured it makes a throwaway
# key under app/build and exports that pair's two TVHOME_* settings for this shell only, so the gate and CI can build a
# release APK and bundle on a machine without the real keys. One throwaway keystore holds both aliases. Such a build only
# measures size: the key is random and lost on exit, and build-and-install.sh never sources this.
# Usage: . launcher/throwaway-key.sh   (a pair set non-empty in the environment or launcher/local.properties is left alone)
_props="$(dirname "${BASH_SOURCE[0]}")/local.properties"
# Same rule as java.util.Properties: NAME=v, NAME: v or NAME v, leading spaces allowed; an empty value is not set.
_set() { [ -n "${!1:-}" ] || grep -qsE "^[[:space:]]*$1([[:space:]]*[=:][[:space:]]*|[[:space:]]+)[^[:space:]=:]" "$_props"; }
_app=1; _up=1
if _set TVHOME_APP_SIGNING_KEYSTORE_PATH && _set TVHOME_APP_SIGNING_KEYSTORE_PASSWORD; then _app=0; fi
if _set TVHOME_UPLOAD_KEYSTORE_PATH && _set TVHOME_UPLOAD_KEYSTORE_PASSWORD; then _up=0; fi
if [ $_app = 1 ] || [ $_up = 1 ]; then
    _dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/app/build"
    mkdir -p "$_dir"
    _jks="$_dir/throwaway.jks"
    _pw="$(od -An -N12 -tx1 /dev/urandom | tr -d ' \n')"
    rm -f "$_jks"
    for _alias in app-signing upload; do
        TVHOME_THROWAWAY_PASSWORD="$_pw" keytool -genkeypair -keystore "$_jks" -storepass:env TVHOME_THROWAWAY_PASSWORD \
            -alias "$_alias" -keyalg RSA -keysize 2048 -validity 2 -dname "CN=throwaway" >/dev/null 2>&1 \
            || { echo "throwaway key: keytool failed (is a JDK on PATH?)" >&2; return 1; }
    done
    if [ $_app = 1 ]; then export TVHOME_APP_SIGNING_KEYSTORE_PATH="$_jks" TVHOME_APP_SIGNING_KEYSTORE_PASSWORD="$_pw"; fi
    if [ $_up = 1 ]; then export TVHOME_UPLOAD_KEYSTORE_PATH="$_jks" TVHOME_UPLOAD_KEYSTORE_PASSWORD="$_pw"; fi
    echo "launcher check: no release key configured for a pair, signed with a throwaway key (size gate only, not installable)"
fi
unset _props _app _up _dir _jks _pw _alias
unset -f _set
