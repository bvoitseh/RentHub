# RentHub

Web platform for peer-to-peer equipment rental (construction tools, photo/video gear, specialised equipment).
Any user can publish listings and book other users' equipment for specific dates for specific dates; the platform guarantees no double booking,
recommends equipment nearby and in season, and lets both sides rate each other.

- Requirements: [`docs/SPECIFICATION.md`](docs/SPECIFICATION.md)
- Architecture map: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- Decisions log: [`docs/DECISIONS.md`](docs/DECISIONS.md)

## Stack

| Part | Technology |
|---|---|
| Backend (`renthub/`) | Java 25, Spring Boot 4.1 (Web MVC, Data JPA, Security, Validation, Mail, Actuator), Flyway, PostgreSQL, Gradle |
| Frontend (`frontend/`) | React 19, TypeScript, Vite 8, React Router, TanStack Query, React Hook Form + Zod, Tailwind CSS 4, Leaflet |
| Infrastructure | Docker Compose: PostgreSQL, Redis (rate limits, e-mail link tokens, geocoding cache), SeaweedFS (S3 photo storage); production adds Nginx and the backend image |

## Prerequisites

- JDK 25, Node.js 22+ (24 recommended), npm 10+
- Docker Desktop (PostgreSQL, Redis and the S3 storage are required by the backend)
- An SMTP account for outgoing e-mail (Gmail with an app password works)

## Run locally

```bash
# 1. infrastructure: PostgreSQL + Redis + S3-compatible photo storage (SeaweedFS; s3-init creates the bucket once)
docker compose up -d postgres redis s3 s3-init

# 2. backend — PostgreSQL on localhost:5433 (database/user/password renthub), Flyway migrations
cd renthub && ./gradlew bootRun               # Windows: gradlew.bat bootRun

# 3. frontend — Vite dev server with /api proxy to :8080
cd frontend && npm install && npm run dev     # http://localhost:5173
```

Useful dev URLs:

| URL | What |
|---|---|
| http://localhost:5173 | the SPA |
| http://localhost:8080/actuator/health | health endpoint |
| `localhost:5433` | PostgreSQL (database `renthub`, user `renthub`, password `renthub`; any SQL client or `docker exec -it renthub-postgres psql -U renthub`) |

### Everything in Docker (D-63)

The same `docker-compose.yml` runs the whole project — PostgreSQL, Redis, SeaweedFS, the backend and the frontend on
Nginx — with one command (stop `bootRun` first: both would run the scheduled jobs on the same database):

```bash
docker compose --profile app up -d --build    # http://localhost  (HTTP_PORT in .env to change the port)
docker compose --profile app stop             # stop everything; plain `docker compose up -d` starts only the services
```

The backend container takes its settings from `.env` but always talks to the compose PostgreSQL, Redis and
SeaweedFS. `STACK_URL` in `.env` (default `http://localhost`) is the address the site is opened at: it becomes
`APP_BASE_URL` (chat origin, e-mail links) and `S3_PUBLIC_URL` (`<STACK_URL>/photos`). Run `--build` again after code
changes. Port 80 is shared with the edge and ngrok setups below — run one at a time.

The application needs no environment variables except SMTP credentials for e-mail. Local configuration lives in
`.env` at the repository root (git-ignored, the single configuration file and the only place for secrets; D-55).
Spring Boot imports it itself
(`spring.config.import`), so it works from Gradle, IntelliJ and `java -jar` alike; Docker Compose reads the same file automatically; the syntax is Java `.properties`
(`KEY=value`, no inline comments; comment a key out to keep the default), and real environment variables take
precedence. Keys it may contain:

| Group | Keys |
|---|---|
| server / app | `SERVER_PORT`, `APP_BASE_URL`, `LOG_LEVEL` (default `DEBUG`), `SESSION_COOKIE_SECURE` (default `false`) |
| database (D-47) | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (defaults: the docker-compose `postgres` service) |
| Redis | `REDIS_HOST`, `REDIS_PORT` (defaults `localhost`, `6379`) |
| SMTP | `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS` |
| admin account (FR-2a) | `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_NAME` (optional) |
| rate limits (NFR-14) | `RATE_LIMIT_LOGIN`, `RATE_LIMIT_REGISTRATION`, `RATE_LIMIT_PASSWORD_RESET`, `RATE_LIMIT_RESEND_VERIFICATION` |
| object storage (FR-4a) | `S3_ENDPOINT`, `S3_REGION`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`, `S3_PUBLIC_URL` (defaults match docker-compose and `infra/seaweedfs/s3.json`), `S3_CHAT_BUCKET` (private bucket for chat files, default `renthub-chat`; D-57) |
| geocoding (FR-4) | `NOMINATIM_URL`, `NOMINATIM_USER_AGENT` (Nominatim's policy requires an identifying User-Agent with contact info) |
| recommendations (FR-16, FR-17) | `START_CITY`, `START_CITY_LAT`, `START_CITY_LON` (Lviv), `RECOMMENDATION_RADIUS_KM` (25), `RECOMMENDATION_LIMIT` (12) |
| reviews (FR-18) | `REVIEW_WINDOW` (default 14d after completion), `REVIEW_REPLY_WINDOW` (14d after publication) |
| e-mail retries (FR-15a) | `MAIL_RETRY_ATTEMPTS` (default 3; pauses 10 s and 60 s are set in `application.yml`) |
| chat (D-57) | `CHAT_NOTIFY_AFTER` (default 5m: how long a message stays unread before its recipient gets one e-mail) |
| booking (FR-10, FR-15b) | `BOOKING_MIN_LEAD_DAYS` (default 1 = from tomorrow), `BOOKING_HORIZON_DAYS` (365), `BOOKING_REQUEST_TTL` (48h) |
| map tiles (frontend) | `VITE_MAP_TILE_URL` in `frontend/.env.local`, optional; OpenStreetMap tiles by default |

Verification and password-reset e-mails go out through the SMTP relay configured in `.env` (`SMTP_*`; Gmail
defaults, so only `SMTP_USERNAME` and `SMTP_PASSWORD` are required). A failed send is logged and the request
still succeeds.

The only preset account is the administrator: it is created at start-up from `ADMIN_EMAIL` and `ADMIN_PASSWORD` in
`.env` (`ADMIN_NAME` is optional, default «Адміністратор») when no administrator exists yet. There is only ever one:
later starts skip creation, and registration never creates an admin. Everyone else registers through the UI as a
user who can both rent and rent out (account type «Приватна особа» by default, «Компанія» optional).

### Chat (D-57)

Users chat from a public profile or a booking («Написати»), the «Повідомлення» page lists the conversations. Messages
arrive live over WebSocket (STOMP at `/ws`; Vite proxies it in dev). Attachments go to the private bucket
`renthub-chat`, which `s3-init` creates; anonymous read is limited to the photos bucket (`infra/seaweedfs/s3.json`).
After pulling this change, restart the storage once so both apply: `docker compose restart s3`, then
`docker compose up -d --force-recreate s3-init`. Voice messages need microphone access in the browser (HTTPS or
localhost).

### Demo data (optional)

`infra/seed/demo-data.sql` adds 6 verified demo owners (4 private persons, 2 companies) and 150 listings around Lviv
with placeholder photos. It is not a migration: run it by hand once; running it again changes nothing. The photo files
are uploaded to the bucket by `s3-init`, so start the infrastructure first (`docker compose up -d postgres redis s3 s3-init`).

Start the backend once (Flyway creates the tables), then from the repository root:

```bash
docker cp infra/seed/demo-data.sql renthub-postgres:/tmp/demo-data.sql
docker exec renthub-postgres psql -U renthub -d renthub -v ON_ERROR_STOP=1 -f /tmp/demo-data.sql
```

Demo logins: `seed.olena@example.com`, `seed.andrii@example.com`, `seed.marta@example.com`,
`seed.taras@example.com`, `seed.budprokat@example.com` (company), `seed.fotozona@example.com` (company), all with the
password `Password123`. The example.com addresses never receive mail.

### Regions and settlements (reference data)

Regions and settlements of Ukraine (D-48) are reference data in migrations V11 and V12, generated from OpenStreetMap
(© OpenStreetMap contributors, ODbL 1.0) and Wikidata (legal status, CC0). The app never calls an external service for
them. To refresh, rarely and by hand:

```bash
python infra/osm/export_settlements.py      # Overpass export, resumable, cache in infra/osm/cache (git-ignored)
python infra/osm/wikidata_status.py         # legal status from Wikidata, resumable
python infra/osm/build_reference.py --report                     # counts per region, remaining ambiguous labels
python infra/osm/build_reference.py --refresh-sql renthub/src/main/resources/db/migration/V<next>__refresh_settlements.sql
```

The refresh migration matches rows by OSM id: new settlements are inserted, renamed or changed ones updated, and
those missing from the export marked inactive (hidden from search). Nothing is deleted, so profiles and listings keep
their settlement. Delete `infra/osm/cache` first to fetch fresh data; the scripts use only the Python standard library
and respect the Overpass / Wikidata usage policies (sequential queries, pauses, identifying User-Agent).

## Build and checks

```bash
cd renthub  && ./gradlew build                # compiles and packages the backend (no tests by policy)
cd frontend && npm run lint && npm run build  # ESLint (150-line limit per file) + type-check + production bundle
```

## Configuration

One configuration for everything, no Spring profiles (`docs/DECISIONS.md` D-17): locally the docker-compose
PostgreSQL (D-54), outgoing e-mail through the `SMTP_*` relay from `.env`. Production is the same application with
other environment variables (its own PostgreSQL via `DB_*`, INFO logs; D-47), see "Deploy" below.

## Deploy (production)

One server (VPS) with Docker. `docker-compose.prod.yml` runs:

| Service | Image | Role |
|---|---|---|
| `frontend` | built from `frontend/Dockerfile` (Node → `nginx:1.28-alpine`) | serves the SPA on port 80, proxies `/api` to the backend and `/photos` (read-only) to SeaweedFS, security headers |
| `backend` | built from `renthub/Dockerfile` (`eclipse-temurin:25-jre-alpine`, non-root) | Spring Boot; healthcheck on `/actuator/health` (Nginx exposes only this endpoint, status only; D-62) |
| `redis` | `redis:8.2.11-alpine` | rate limits, e-mail link tokens, geocoding cache |
| `s3`, `s3-init` | `chrislusf/seaweedfs:4.50` | photo storage with a persistent volume; `s3-init` creates the bucket |

PostgreSQL is **not** in the compose file: the backend connects to an existing PostgreSQL server (database already
created). On the first start Flyway creates all tables, so the database's `public` schema must be empty then.

1. Install Docker Engine with the Compose plugin; clone the repository (e.g. to `/opt/renthub`).
2. Create `.env` in the repository root (git-ignored, never commit it; the server's own copy, with production values —
   the local `.env` lists them in its "Production" block):

   ```properties
   DB_URL=jdbc:postgresql://host.docker.internal:5432/renthub
   DB_USERNAME=renthub_user
   DB_PASSWORD=...
   APP_BASE_URL=http://your-domain
   S3_PUBLIC_URL=http://your-domain/photos
   S3_ACCESS_KEY=...            # any random values; SeaweedFS is configured from them
   S3_SECRET_KEY=...
   ADMIN_EMAIL=...              # the preset administrator (FR-2a)
   ADMIN_PASSWORD=...
   SMTP_HOST=...                # SMTP relay; SMTP_PORT, SMTP_USERNAME, SMTP_PASSWORD, SMTP_AUTH, SMTP_STARTTLS
   NOMINATIM_USER_AGENT=RentHub/1.0 (contact e-mail)
   PG_CONTAINER=...             # for backups: PostgreSQL container, database and role
   PG_DB=renthub
   PG_USER=...
   ```

   Optional: `HTTP_PORT` (default 80), `LOG_LEVEL` (INFO), `S3_BUCKET`, `CSP_IMG_SRC_EXTRA` (origin of an external S3
   provider's public URL, added to the Content-Security-Policy), `BACKUP_DIR` (`./backups`), `RETENTION_DAYS` (14) and
   every key from the configuration table above.
3. Point the backend at PostgreSQL, one of:
   - **PostgreSQL published on the host** (e.g. a container started with `-p 5432:5432`): keep
     `DB_URL=jdbc:postgresql://host.docker.internal:5432/<db>`; the compose file maps `host.docker.internal` to the host
     (`extra_hosts: host-gateway`). On Linux PostgreSQL must listen on the Docker bridge address too and `pg_hba.conf`
     must allow the Docker subnet.
   - **PostgreSQL container on a Docker network:** set `PG_NETWORK=<network name>` and
     `DB_URL=jdbc:postgresql://<postgres container name>:5432/<db>`, then add the override file to every command:
     `-f docker-compose.prod.yml -f docker-compose.prod.pgnet.yml`.
4. Start: `docker compose -f docker-compose.prod.yml up -d --build` (Compose reads `.env` itself), then check
   `docker compose -f docker-compose.prod.yml ps` (backend `healthy`) and open `http://your-domain`.
5. Update: `git pull`, then the same `up -d --build`; Flyway applies new migrations on start.

### Backups and restore (NFR-2)

`infra/backup/backup.sh` writes `BACKUP_DIR/<db>_<date>.sql.gz` with `pg_dump` run inside the PostgreSQL container
(settings `PG_CONTAINER`, `PG_DB`, `PG_USER` from `.env`) and deletes dumps older than `RETENTION_DAYS` days. Daily
at 03:30 via cron:

```cron
30 3 * * * cd /opt/renthub && ./infra/backup/backup.sh >> /var/log/renthub-backup.log 2>&1
```

Restore — always into a **new** database first, never over the live one:

```bash
docker exec <pg container> createdb -U <role> renthub_restore
gunzip -c backups/renthub_<date>.sql.gz | docker exec -i <pg container> psql -U <role> -d renthub_restore -v ON_ERROR_STOP=1
docker exec <pg container> psql -U <role> -d renthub_restore -c "select count(*) from flyway_schema_history"
```

To put it into service, stop the stack, point `DB_URL` at `renthub_restore` (or rename the databases while the
stack is stopped) and start it again.

### Enabling HTTPS

`docker-compose.prod.yml` still serves plain HTTP (D-47). The HTTPS server block exists as
`infra/nginx/renthub-https.conf.template` and is used by the edge setup below; both share the routes and headers in
`infra/nginx/renthub-locations.inc.template`.

### Public HTTPS from this machine (DuckDNS, D-60)

Publishes the site at `https://<name>.duckdns.org` while Spring Boot runs locally (`bootRun`) — no VPS and no tunnel.
`docker-compose.edge.yml` runs Nginx with the built SPA (proxying `/api`, `/ws`, `/photos` to the host), an acme.sh
daemon (Let's Encrypt certificate via the DuckDNS DNS-01 challenge, renewed automatically) and a DuckDNS IP updater.

Requires a public IP on the router (no CGNAT: the router's WAN address equals the address shown by `curl ifconfig.me`).

1. Sign in at https://www.duckdns.org, create a subdomain and copy the token (a secret: only into `.env`).
2. On the router reserve the machine's LAN address in DHCP and forward TCP **80** and **443** to it. On Windows allow
   them in the firewall (PowerShell as administrator):
   `New-NetFirewallRule -DisplayName "RentHub HTTP/HTTPS" -Direction Inbound -Protocol TCP -LocalPort 80,443 -Action Allow`
3. Add to `.env`:

   ```properties
   DOMAIN=myrenthub.duckdns.org
   DUCKDNS_TOKEN=...
   APP_BASE_URL=https://myrenthub.duckdns.org
   S3_PUBLIC_URL=https://myrenthub.duckdns.org/photos
   SESSION_COOKIE_SECURE=true
   ```

   `APP_BASE_URL` is the only origin the chat WebSocket accepts and the base of e-mail links, so while it points at the
   domain the chat works there and not on `http://localhost:5173`; set it back for local development.
4. Start the local services and the backend as in "Run locally" (`docker compose up -d`, then `bootRun`).
5. Issue the certificate once (the daemon renews it later):

   ```bash
   docker compose -f docker-compose.edge.yml run --rm acme --issue --dns dns_duckdns -d myrenthub.duckdns.org --server letsencrypt --dnssleep 60
   docker compose -f docker-compose.edge.yml run --rm acme --install-cert -d myrenthub.duckdns.org --ecc --key-file /certs/privkey.pem --fullchain-file /certs/fullchain.pem
   ```

6. Start: `docker compose -f docker-compose.edge.yml up -d --build`. Open the site from a phone on mobile data (many
   routers cannot reach their own public address from inside the network). Run the same command after frontend
   changes; stop with `docker compose -f docker-compose.edge.yml stop`.

While the machine sleeps or the backend is stopped the site answers 502. Do not run it together with
`docker-compose.prod.yml` (both publish port 80).

### Public HTTPS through ngrok (D-61)

The same, without any router or firewall changes: the ngrok agent connects out and serves
`https://<your-domain>.ngrok-free.app` (ngrok's free static domain; the agent is free but not open source).
`docker-compose.ngrok.yml` runs Nginx with the built SPA (no published port) and the agent.

1. In the ngrok dashboard copy the authtoken and the static domain.
2. In `.env`:

   ```properties
   NGROK_AUTHTOKEN=...
   NGROK_DOMAIN=truly-concise-rabbit.ngrok-free.app
   APP_BASE_URL=https://truly-concise-rabbit.ngrok-free.app
   S3_PUBLIC_URL=https://truly-concise-rabbit.ngrok-free.app/photos
   SESSION_COOKIE_SECURE=true
   ```

3. Start the local services and the backend (restart `bootRun` after changing `.env`), then
   `docker compose -f docker-compose.ngrok.yml up -d --build`; stop with `docker compose -f docker-compose.ngrok.yml stop`.

The free plan shows an ngrok warning page on the first visit from a browser («Visit Site» once). Run either this or the
DuckDNS edge, not both: `APP_BASE_URL` can name only one public address.

## Git workflow

`main` (releases) ← `develop` (integration) ← `feature/<name>`. Conventional Commits with FR/NFR references.
See `CLAUDE.md` §1.4.
