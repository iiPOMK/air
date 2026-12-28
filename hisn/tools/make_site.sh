#!/bin/sh
# Builds the phone APK, signs it and packs the website.
# Usage: tools/make_site.sh <key folder> <out.zip> [extra gradle arguments]
set -e
cd "$(dirname "$0")/.."
key=$1; out=$2; shift 2
gradle -q "$@" clean assembleRelease
tools/sign.sh "$key" app/build/outputs/apk/release/app-release.apk site/hisn.apk
rm -f "$out"
(cd site && zip -qr -X "$out" .)
