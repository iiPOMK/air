#!/bin/sh
# Signs a release with the private key, as a successor of the public one in app/sideload.keystore.
# Usage: tools/sign.sh <folder with hisn.keystore and password.txt> <in.apk> <out.apk>
# The folder must never be committed: whoever has it can publish updates that phones accept.
set -e
key=$1/hisn.keystore
pass=file:$1/password.txt
old="--ks app/sideload.keystore --ks-key-alias hisn --ks-pass pass:android"
cd "$(dirname "$0")/.."
[ -f "$1/lineage" ] || apksigner rotate --out "$1/lineage" --old-signer $old \
    --new-signer --ks "$key" --ks-key-alias hisn --ks-pass "$pass"
apksigner sign --out "$3" --lineage "$1/lineage" --rotation-min-sdk-version 28 $old \
    --next-signer --ks "$key" --ks-key-alias hisn --ks-pass "$pass" "$2"
rm -f "$3.idsig"
