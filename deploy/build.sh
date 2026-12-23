#!/bin/bash
# Builds the server and the dashboard in this checkout.
set -euo pipefail
cd "$(dirname "$0")/.."
umask 022
for part in server admin; do
  (cd $part && npm ci --ignore-scripts --no-audit --no-fund && npm run build)
done
