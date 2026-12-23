#!/bin/bash
# Installs the DoodleFlow server and dashboard on AlmaLinux, with or without cPanel. Run as root:
#   bash install.sh admin.example.com
# Safe to run again: it continues where something was missing and keeps the data, accounts and settings.
set -euo pipefail

domain=${1:-}
branch=${BRANCH:-main}
code=/opt/doodleflow
settings=/etc/doodleflow/server.env
data=/var/lib/doodleflow

step() { printf '\n\033[1m== %s\033[0m\n' "$*"; }
fail() { printf '\n\033[31mStopped: %s\033[0m\n' "$*" >&2; exit 1; }
trap 'printf "\n\033[31mThe step above failed. Copy the last lines and ask for help; running the installer again is safe.\033[0m\n" >&2' ERR

[ "$(id -u)" = 0 ] || fail "run this as root."
command -v dnf >/dev/null || fail "this installer is for AlmaLinux and its relatives."
[[ $domain =~ ^([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,}$ ]] || fail "give the address of the dashboard in small letters, for example: bash install.sh admin.example.com"
[ -d /usr/local/cpanel ] && cpanel=yes || cpanel=no

step "Checking that $domain leads to this server"
address=$(getent ahostsv4 "$domain" | awk 'NR == 1 { print $1 }' || true)
[ -n "$address" ] || fail "$domain does not exist yet. Add an A record with the address of this server at your domain provider, wait a few minutes and run this again."
if ! hostname -I | tr ' ' '\n' | grep -qxF "$address"; then
  echo "$domain leads to $address, but this server has: $(hostname -I)"
  read -r -p "Is $address the public address of this server? [y/N] " answer
  [[ $answer = [yY]* ]] || fail "correct the A record of $domain and run this again."
fi

if [ $cpanel = yes ]; then
  account=$(awk -v name="$domain:" '$1 == name { print $2 }' /etc/userdomains)
  [ -n "$account" ] || fail "create $domain in cPanel first (Domains > Create a New Domain), then run this again."
elif ss -Hltnp '( sport = :80 or sport = :443 )' | grep -v nginx | grep -q .; then
  fail "another web server than Nginx already uses port 80 or 443. See docs/DEPLOYMENT.md."
fi

step "Installing Node.js and Git"
if ! node -e 'const [a, b] = process.versions.node.split("."); process.exit(a > 22 || (a == 22 && b >= 13) ? 0 : 1)' 2>/dev/null; then
  dnf module reset -y nodejs >/dev/null 2>&1 || true
  curl -fsSL https://rpm.nodesource.com/setup_24.x -o /root/nodesource_setup.sh
  bash /root/nodesource_setup.sh
  dnf install -y nodejs
fi
command -v git >/dev/null || dnf install -y git
node --version

step "Downloading and building (a few minutes)"
[ -d $code/.git ] || git clone --branch "$branch" https://github.com/moien86/doodleflow.git $code
if [ "$(awk '/MemTotal|SwapTotal/ { sum += $2 } END { print int(sum / 1024) }' /proc/meminfo)" -lt 1500 ] && [ ! -e /swapfile ]; then
  echo "Little memory: adding 2 GB of swap"
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi
$code/deploy/build.sh

step "Settings"
id doodleflow >/dev/null 2>&1 || useradd --system --home-dir $data --shell /sbin/nologin doodleflow
install -d -m 750 /etc/doodleflow
install -d -o doodleflow -g doodleflow -m 700 $data
[ -e $settings ] || install -m 600 $code/server/.env.example $settings
sed -i "s#^PUBLIC_URL=.*#PUBLIC_URL=https://$domain#" $settings
if [ $cpanel = yes ]; then
  sed -i '/^#\?TRUSTED_PROXIES=/d' $settings
  echo "TRUSTED_PROXIES=$(echo loopback "$address" $(hostname -I) | tr ' ' '\n' | awk '!seen[$0]++' | paste -sd,)" >> $settings
fi
port=$(. $settings; echo "${PORT:-4310}")

step "Your account for the dashboard"
if [ -z "$($code/deploy/admin.sh list)" ]; then
  read -r -p "Choose a user name: " name
  until $code/deploy/admin.sh add "$name"; do read -r -p "Once more. User name: " name; done
else
  echo "Already there: $($code/deploy/admin.sh list | cut -f1 | paste -sd' ')"
fi

step "Starting the server"
cp $code/deploy/doodleflow.service $code/deploy/doodleflow-backup.service $code/deploy/doodleflow-backup.timer /etc/systemd/system/
systemctl daemon-reload
systemctl enable doodleflow
systemctl restart doodleflow
systemctl enable --now doodleflow-backup.timer
for _ in $(seq 15); do curl -fsS "http://127.0.0.1:$port/v1/health" >/dev/null 2>&1 && break; sleep 1; done
curl -fsS "http://127.0.0.1:$port/v1/health" >/dev/null || fail "the server does not answer. Look at: journalctl -u doodleflow -n 50 --no-pager"

if [ $cpanel = yes ]; then
  step "Connecting it to cPanel"
  apachectl -M 2>/dev/null | grep -q proxy_http_module || dnf install -y ea-apache24-mod_proxy ea-apache24-mod_proxy_http
  /usr/local/cpanel/bin/autossl_check --user="$account" || echo "AutoSSL reported a problem; continuing."
  folder=/etc/apache2/conf.d/userdata/ssl/2_4/$account/$domain
  mkdir -p "$folder"
  sed "s/127\.0\.0\.1:4310/127.0.0.1:$port/" $code/deploy/cpanel-apache.conf > "$folder/doodleflow.conf"
  /usr/local/cpanel/scripts/ensure_vhost_includes --user="$account"
  /usr/local/cpanel/scripts/rebuildhttpdconf
  if ! apachectl configtest; then
    rm "$folder/doodleflow.conf"
    /usr/local/cpanel/scripts/rebuildhttpdconf
    fail "Apache refused the new settings, so they were removed again. Your other websites are not affected."
  fi
  /usr/local/cpanel/scripts/restartsrv_httpd
else
  step "Installing Nginx and the certificate"
  dnf install -y epel-release
  dnf install -y nginx certbot python3-certbot-nginx
  # Certbot has added HTTPS to an existing file; do not lose that.
  if ! grep -qsF "server_name $domain;" /etc/nginx/conf.d/doodleflow.conf; then
    sed "s/admin\.example\.com/$domain/; s/127\.0\.0\.1:4310/127.0.0.1:$port/" $code/deploy/nginx.conf > /etc/nginx/conf.d/doodleflow.conf
  fi
  # Nginx does not start at all when it is told to use IPv6 on a server without it.
  if [ ! -e /proc/net/if_inet6 ]; then sed -i '/listen *\[::\]/d' /etc/nginx/nginx.conf /etc/nginx/conf.d/doodleflow.conf; fi
  if command -v getenforce >/dev/null && [ "$(getenforce)" != Disabled ]; then setsebool -P httpd_can_network_connect 1; fi
  if command -v firewall-cmd >/dev/null && firewall-cmd --state >/dev/null 2>&1; then
    firewall-cmd --permanent --add-service=http --add-service=https
    firewall-cmd --reload
  fi
  nginx -t
  systemctl enable --now nginx
  systemctl reload nginx
  certbot --nginx --redirect --keep-until-expiring -d "$domain"
  systemctl enable --now certbot-renew.timer
fi

step "Checking https://$domain"
for _ in $(seq 10); do
  if curl -fsS --max-time 10 "https://$domain/v1/health" 2>/dev/null | grep -q '"ok"'; then
    printf '\n\033[32mFinished. Open https://%s and sign in.\033[0m\n' "$domain"
    exit 0
  fi
  sleep 3
done
if [ $cpanel = yes ]; then
  fail "the server runs, but https://$domain does not reach it yet. The certificate can take some minutes: check SSL/TLS Status in cPanel, then run this again."
fi
fail "the server runs, but https://$domain does not reach it. Your VPS provider may block ports 80 and 443 in its own firewall."
