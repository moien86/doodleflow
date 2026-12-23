#!/bin/bash
# Installs the newest version: backup, download, build, restart, check. Run as root.
set -euo pipefail
cd /opt/doodleflow
before=$(git rev-parse --short HEAD)
deploy/backup.sh
git pull --ff-only
deploy/build.sh
systemctl restart doodleflow
port=$(. /etc/doodleflow/server.env; echo "${PORT:-4310}")
for _ in $(seq 15); do
  if curl -fsS "http://127.0.0.1:$port/v1/health" 2>/dev/null; then
    echo; echo "Updated from $before to $(git rev-parse --short HEAD)."
    exit 0
  fi
  sleep 1
done
echo "The new version does not answer. Look at: journalctl -u doodleflow -n 50" >&2
echo "The version before was $before; docs/DEPLOYMENT.md explains how to go back." >&2
exit 1
