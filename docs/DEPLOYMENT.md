# Putting the dashboard on your VPS

For AlmaLinux 8, 9 or 10, with or without cPanel. At the end `https://admin.example.com` shows the dashboard, and the app can
report to the same address.

## The easy way

1. At your domain provider, or in cPanel's *Zone Editor*, add an **A record**: name `admin`, value: the IPv4 address of the VPS.
2. Only with cPanel: *Domains* → *Create a New Domain* → `admin.example.com`, with its own document root.
3. Open a terminal on the server: `ssh root@your-server`, or *Terminal* in WHM. Paste this, with your own address at the end:

```bash
curl -fsSL https://raw.githubusercontent.com/moien86/doodleflow/main/deploy/install.sh -o install.sh && bash install.sh admin.example.com
```

It asks for a user name and a password for the dashboard, and certbot asks for your email address. It does everything up to step 8
below. If it stops, it says why; correct that and run it again. On a cPanel server, also turn off caching for this account if
*NGINX Manager* is on (step 7B).

Continue with [Connect the app](#9-connect-the-app).

## Step by step

The same by hand, in about half an hour.

Replace **admin.example.com** with your own subdomain everywhere. Run all commands as root (`ssh root@your-server`).

How it fits together:

```
phone / browser ── HTTPS ──> Nginx (or cPanel's web server) ──> Node on 127.0.0.1:4310 ──> /var/lib/doodleflow/doodleflow.db
```

| Path | What |
|---|---|
| `/opt/doodleflow` | The code, a checkout of this repository |
| `/etc/doodleflow/server.env` | Your settings |
| `/var/lib/doodleflow` | Database and backups. The only place the server can write to |

## 1. Point the subdomain to the server

At your domain provider, or in cPanel's *Zone Editor*, add an **A record**: name `admin`, value: the IPv4 address of the VPS.
Do not add an AAAA record unless the server has a working IPv6 address. Check it:

```bash
getent hosts admin.example.com
```

It must print the address of your VPS. New records can take a while.

## 2. Install Node.js 24 and Git

```bash
dnf module reset -y nodejs || true
```

```bash
curl -fsSL https://rpm.nodesource.com/setup_24.x -o /root/nodesource_setup.sh && bash /root/nodesource_setup.sh
```

```bash
dnf install -y nodejs git && node --version
```

It must print `v24` or newer. If an older version appears, AlmaLinux's own package won; run
`dnf module disable -y nodejs`, `dnf remove -y nodejs` and the last command again.

## 3. Get the code and build it

```bash
git clone https://github.com/moien86/doodleflow.git /opt/doodleflow
```

```bash
/opt/doodleflow/deploy/build.sh
```

`server` and `deploy` have to be on the main branch for this, so merge the pull request first. To try it before merging, add
`--branch <name of the branch>` to `git clone`.

A build needs about 1 GB of memory. If it stops with `Killed`, add swap once and repeat it:

```bash
fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile && echo '/swapfile none swap sw 0 0' >> /etc/fstab
```

## 4. Settings

```bash
useradd --system --home-dir /var/lib/doodleflow --shell /sbin/nologin doodleflow
```

```bash
install -d -m 750 /etc/doodleflow && install -m 600 /opt/doodleflow/server/.env.example /etc/doodleflow/server.env
```

```bash
install -d -o doodleflow -g doodleflow -m 700 /var/lib/doodleflow
```

```bash
nano /etc/doodleflow/server.env
```

| Setting | Value |
|---|---|
| `PUBLIC_URL` | `https://admin.example.com` – exactly what the browser shows, with `https://` and without a slash at the end |
| `HOST` | Leave `127.0.0.1`. Then the internet can only reach the server through HTTPS |
| `PORT` | Leave `4310`, unless something else uses it. If you change it, change it in the web server's file too |
| `DATABASE` | Leave `/var/lib/doodleflow/doodleflow.db` |
| `TRUSTED_PROXIES` | Only with cPanel: `loopback,` and the address of your VPS, e.g. `loopback,203.0.113.10` |

Passwords are only in the database, as hashes. The settings for selling Premium are explained in
[SELLING.md](SELLING.md); `MYKET_ACCESS_TOKEN` is a secret, so keep this file readable for root only.

## 5. Create your account

```bash
/opt/doodleflow/deploy/admin.sh add yourname
```

It asks for a password twice, at least 12 characters, and shows nothing while you type. For somebody who may look but not
change anything, add `viewer` at the end.

## 6. Start the server

```bash
cp /opt/doodleflow/deploy/doodleflow.service /opt/doodleflow/deploy/doodleflow-backup.* /etc/systemd/system/
```

```bash
systemctl daemon-reload && systemctl enable --now doodleflow doodleflow-backup.timer
```

```bash
curl http://127.0.0.1:4310/v1/health
```

`{"status":"ok"}` means that it runs. It starts again after a crash and after a reboot.

## 7. Web server and HTTPS

Follow **A** if the server has no cPanel, **B** if it does. Do not install another Nginx on a cPanel server; it would
fight with cPanel over the ports.

### A. Without cPanel: Nginx and Let's Encrypt

```bash
dnf install -y epel-release && dnf install -y nginx certbot python3-certbot-nginx
```

```bash
sed 's/admin.example.com/YOUR.SUBDOMAIN/' /opt/doodleflow/deploy/nginx.conf > /etc/nginx/conf.d/doodleflow.conf
```

Put your real subdomain in place of `YOUR.SUBDOMAIN` before you run it. SELinux forbids Nginx to talk to other programs until you allow it:

```bash
setsebool -P httpd_can_network_connect 1
```

If `firewall-cmd --state` prints `running`, open the ports (some providers have a firewall in their control panel too):

```bash
firewall-cmd --permanent --add-service=http --add-service=https && firewall-cmd --reload
```

```bash
nginx -t && systemctl enable --now nginx && systemctl reload nginx
```

Get the certificate. This also sends visitors from http to https:

```bash
certbot --nginx --redirect -d admin.example.com
```

```bash
systemctl enable --now certbot-renew.timer && certbot renew --dry-run
```

The last command must end with a success message; from then on certificates renew themselves.

### B. With cPanel

This uses cPanel's own way to extend a site, so it survives cPanel updates. It works the same whether WHM's *NGINX Manager* is on or
off: Nginx, if installed, stays in front and passes requests on.

1. In cPanel, open *Domains* → *Create a new domain*, enter `admin.example.com`, and take a separate document root. Its folder stays empty.
2. In cPanel, open *SSL/TLS Status*, select the subdomain and click *Run AutoSSL*. Wait until it has a certificate.
3. In WHM, open *EasyApache 4* → *Customize* → *Apache Modules* and make sure `mod_proxy` and `mod_proxy_http` are installed.
4. Connect the subdomain to the server. Replace `USER` with the name of the cPanel account:

```bash
mkdir -p /etc/apache2/conf.d/userdata/ssl/2_4/USER/admin.example.com
```

```bash
cp /opt/doodleflow/deploy/cpanel-apache.conf /etc/apache2/conf.d/userdata/ssl/2_4/USER/admin.example.com/doodleflow.conf
```

```bash
/usr/local/cpanel/scripts/ensure_vhost_includes --user=USER
```

```bash
/usr/local/cpanel/scripts/rebuildhttpdconf && apachectl configtest && /usr/local/cpanel/scripts/restartsrv_httpd
```

5. Send visitors from http to https: turn on *Force HTTPS Redirect* for the subdomain in cPanel's *Domains*. If cPanel does not
   offer it, open the address with `https://`; the server only accepts that.
6. If NGINX Manager is on, open it in WHM, turn caching off for this account and clear the cache.

cPanel's *Setup Node.js App* is not used: this way the server runs with its own user and starts by itself.

cPanel keeps access logs with IP addresses for every site. Mention that in your privacy policy, or shorten how long they are
kept in cPanel's *Raw Access*.

## 8. Check it

```bash
curl -s https://admin.example.com/v1/health; curl -s https://admin.example.com/v1/templates | grep -c '^T|'
```

It must print `{"status":"ok"}` and `66`. Then open `https://admin.example.com`, sign in, and look at *Templates*. The other
pages stay empty until an app reports something.

## 9. Connect the app

Phones only know the server if its address was built into the app:

```bash
./gradlew assembleDebug -Pdoodleflow.serverUrl=https://admin.example.com
```

Run this on the computer with the Android SDK, not on the VPS. Install `app/build/outputs/apk/debug/app-debug.apk`. The app asks once whether it may
share statistics. After agreeing, open it again or make a drawing; you appear under *Users* within moments. Template
changes reach a phone the next time the app starts.

## Update

```bash
/opt/doodleflow/deploy/update.sh
```

It backs up the database, downloads the main branch, builds it, restarts the server and checks that it answers. If the build fails, the
old version keeps running. Changes to the files in `deploy/` that you copied (steps 6 and 7) have to be copied again.

Keep the system itself current as well: `dnf upgrade`.

### Go back to the version before

`update.sh` prints it, for example `1a2b3c4`:

```bash
cd /opt/doodleflow && git reset --hard 1a2b3c4 && deploy/build.sh && systemctl restart doodleflow
```

If the log then says that the database is from a newer version, restore the backup the update made.

## Backups

Every night at 03:20 a copy goes to `/var/lib/doodleflow/backups`; the last 14 are kept. They are on the same machine, so
copy them away from time to time, on your own computer:

```bash
scp "root@your-server:/var/lib/doodleflow/backups/*.db" .
```

Make one now:

```bash
/opt/doodleflow/deploy/backup.sh
```

Restore one, replacing `FILE`. This discards everything since that backup:

```bash
systemctl stop doodleflow && cd /var/lib/doodleflow && rm -f doodleflow.db-wal doodleflow.db-shm && install -o doodleflow -g doodleflow -m 600 backups/FILE doodleflow.db && systemctl start doodleflow
```

## Accounts

```bash
/opt/doodleflow/deploy/admin.sh list
```

`password <name>` sets a new password if somebody forgot it, `remove <name>` deletes an account.

## When something is wrong

Look at the log first:

```bash
journalctl -u doodleflow -n 50 --no-pager
```

| You see | Reason |
|---|---|
| *502 Bad Gateway* or *503* | The server is not running (`systemctl status doodleflow`), or SELinux blocks Nginx (step 7A, `setsebool`) |
| *This request did not come from the dashboard* | `PUBLIC_URL` differs from the address in the browser. Correct it and run `systemctl restart doodleflow` |
| Signing in works, but the login page comes back | You opened the page with `http://`. Use `https://` |
| *Rate limit exceeded* | Ten attempts to sign in within 15 minutes. Wait, or run `systemctl restart doodleflow` |
| Saving a template gives *403* on cPanel | ModSecurity. Check that `cpanel-apache.conf` was included (step 7B) |
| cPanel shows an empty folder instead of the dashboard | The include is not active: repeat the last two commands of step 7B and check `USER` and the domain in the path |
| `The dashboard is not built` in the log | Run `/opt/doodleflow/deploy/build.sh`, then restart |
| No users appear | The app was built without the address, or its user did not agree (*Settings → Share usage statistics*) |
