#!/bin/bash
# Manages dashboard accounts and backups. Run as root: deploy/admin.sh add <user name>
set -euo pipefail
set -a; . /etc/doodleflow/server.env; set +a
cd /opt/doodleflow/server
exec setpriv --reuid=doodleflow --regid=doodleflow --init-groups \
  node --disable-warning=ExperimentalWarning dist/cli.js "$@"
