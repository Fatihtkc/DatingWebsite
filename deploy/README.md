# Deploying SoulM on one server

Everything runs in containers on one Linux server (2 CPUs, 4 GB RAM and 40 GB disk are enough to start): Caddy (HTTPS, the web app, and the way in to the API), the backend, MySQL 8.4, Redis, Prometheus and Grafana. Only Caddy is reachable from the internet.

## First start

1. Install Docker Engine with the Compose plugin. Open ports 80 and 443. Point the DNS record of your host name at the server.
2. Clone the repository on the server and create the configuration:

   ```bash
   bash deploy/init-env.sh      # writes deploy/.env with generated secrets (gitignored, readable only by you)
   nano deploy/.env             # fill in SITE_HOST, MAIL_USERNAME and MAIL_PASSWORD
   ```

   Keep a copy of `deploy/.env` in a password manager. Without `JWT_SECRET` everyone has to log in again. Without `DB_PASSWORD` the application cannot open its database.
3. Start and check:

   ```bash
   cd deploy
   docker compose up -d --build --wait
   bash smoke.sh
   ```

   Caddy requests the TLS certificate on its own. The database is created and migrated on the first start.
4. There is no staff account yet. Create the first manager once; the script asks for the details and never shows the password:

   ```bash
   bash create-manager.sh
   ```

   That manager hires the others in the application.

**Push notifications** are off by default. To turn them on, put the Firebase service account key outside the repository, then set `FIREBASE_ENABLED=true`, `FIREBASE_KEY_FILE` and the `VITE_FIREBASE_*` values in `.env`. The key must be readable by uid 10001 (`chown 10001 firebase.json && chmod 400 firebase.json`).

## Updating

```bash
bash deploy/backup.sh /var/backups/soulm
git pull
cd deploy && docker compose up -d --build --wait && bash smoke.sh
```

Requests in progress finish before the old backend stops. The site is unavailable while the new one starts (about 30 seconds). Database migrations run at that start and are not undone by going back to an older version: restore the backup for that.

## Backups

`bash deploy/backup.sh <directory>` writes the database and the photos and keeps the last 14. Run it every night from cron, and copy the directory to another machine:

```
30 3 * * * bash /opt/soulm/deploy/backup.sh /var/backups/soulm
```

`bash deploy/restore.sh <backup>.sql.gz` puts one back (it replaces the current data and asks first). CI backs up, wipes and restores a deployment on every run. Backups hold personal data: protect them like the server.

## Monitoring

Grafana listens on the server's own loopback address only. Open a tunnel, then http://localhost:3001 (user `admin`, password `GRAFANA_PASSWORD` in `.env`):

```bash
ssh -L 3001:localhost:3001 you@server
```

The **SoulM** dashboard shows traffic, errors, response times, database connections, memory, free photo disk, logins, e-mails, pushes and the moderation queues. The alert rules are in `monitoring/alerts.yml` and appear in the dashboard's "Firing alerts" panel. **Nobody is notified yet**: add a contact point (e-mail, Telegram, Slack) in Grafana under Alerting.

Logs: `docker compose logs -f backend` (one JSON object per line). Every response carries `X-Request-Id`; search the logs for that value to find what a request did.

## Trying it on your own machine

Set `SITE_HOST=soulm.test`, `CADDY_TLS=tls internal`, `HTTP_PORT=8480` and `HTTPS_PORT=8443` in `.env`, then start it and run `smoke.sh`. `docker compose down -v` removes it **with its data**.
