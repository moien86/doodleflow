#!/bin/bash
# Writes a copy of the database to /var/lib/doodleflow/backups and keeps the last 14. Run as root.
set -euo pipefail
folder=/var/lib/doodleflow/backups
install -d -o doodleflow -g doodleflow -m 700 "$folder"
"$(dirname "$0")/admin.sh" backup "$folder/$(date +%Y-%m-%d_%H%M%S).db"
ls -1t "$folder"/*.db | tail -n +15 | xargs -r rm --
