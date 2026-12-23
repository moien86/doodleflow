#!/bin/bash
# Runs PremiumJourneyTest on a release build that sells Premium, with a key pair made up for this run.
set -euo pipefail
cd "$(dirname "$0")/.."
folder=$(mktemp -d)
trap 'rm -r "$folder"' EXIT
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$folder/key.pem" 2>/dev/null
public=$(openssl pkey -in "$folder/key.pem" -pubout -outform DER | base64 | tr -d '\n')
DOODLEFLOW_TEST_PRIVATE_KEY=$(openssl pkcs8 -topk8 -nocrypt -in "$folder/key.pem" -outform DER | base64 | tr -d '\n')
export DOODLEFLOW_TEST_PRIVATE_KEY
./gradlew :app:testReleaseUnitTest --tests '*PremiumJourneyTest' -Pdoodleflow.myketPublicKey="$public" "$@"
