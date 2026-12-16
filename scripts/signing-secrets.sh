#!/usr/bin/env bash
# Gives a GitHub repository the keys its workflow signs with: the debug key of this computer for builds of main, and a
# key of its own for releases. Run it once. It makes the release key when there is none yet, and never replaces it.
set -euo pipefail

repo=${1:?"Usage: $0 owner/repository"}
debug=~/.android/debug.keystore
folder=${SIGNING_FOLDER:-~/.manga-vr}
release=$folder/release.keystore
password=$folder/release.password

[ -f "$debug" ] || { echo "No $debug yet. Build the app once first."; exit 1; }
if [ ! -f "$release" ]; then
    mkdir -p "$folder"
    chmod 700 "$folder"
    (umask 077 && openssl rand -hex 24 | tr -d '\n' > "$password")
    keytool -genkeypair -keystore "$release" -storetype PKCS12 -storepass:file "$password" \
        -alias manga-vr -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Manga VR"
    chmod 600 "$release"
fi

base64 < "$debug" | gh secret set DEBUG_KEYSTORE --repo "$repo"
base64 < "$release" | gh secret set RELEASE_KEYSTORE --repo "$repo"
gh secret set RELEASE_PASSWORD --repo "$repo" < "$password"
echo "Done. Keep a copy of $folder somewhere safe: without it, no release can update an installed one."
