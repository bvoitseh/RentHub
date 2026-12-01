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
changes. Port 80 is shared with the `edge` profile (see "Deploy") — run one profile at a time.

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
| object storage (FR-4a) | `S3_ENDPOINT`, `S3_REGION`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`, `S3_PUBLIC_URL` (defaults match docker-compose, whose SeaweedFS is configured from the same keys), `S3_CHAT_BUCKET` (private bucket for chat files, default `renthub-chat`; D-57) |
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
`renthub-chat`, which `s3-init` creates; anonymous read is limited to the photos bucket (`infra/seaweedfs/s3-entrypoint.sh`).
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
other environment variables (INFO logs, optionally an existing PostgreSQL; D-47), see "Deploy" below.

## Deploy (production)

One server with Docker runs the whole project from `docker-compose.yml` (D-63); the profile picks the front door:

| Service | Profile | Image | Role |
|---|---|---|---|
| `postgres`, `redis`, `s3`, `s3-init` | always | `postgres:18-alpine`, `redis:8.2.11-alpine`, `chrislusf/seaweedfs:4.50` | database; rate limits, tokens, caches; photo and chat-file storage (`s3-init` creates the buckets) |
| `backend` | `app`, `edge`, `tunnel` | built from `renthub/Dockerfile` (`eclipse-temurin:25-jre-alpine`, non-root) | Spring Boot; not published, reached through Nginx |
| `frontend` | `app` | built from `frontend/Dockerfile` (Node → `nginx:1.28-alpine`) | SPA over HTTP on `HTTP_PORT` (80); proxies `/api`, `/ws`, `/actuator/health` (status only, D-62), `/photos` (read-only) |
| `edge` | `edge` | the same frontend image | the same over HTTPS on 80/443 (80 redirects), HSTS |
| `acme`, `duckdns` | `edge` | `neilpang/acme.sh:3.1.5` | Let's Encrypt certificate via DuckDNS DNS-01 (auto-renewed); DuckDNS IP updater |
| `tunnel` | `tunnel` | the same frontend image | the same over HTTP, not published; reached only by `ngrok` |
| `ngrok` | `tunnel` | `ngrok/ngrok:3.39.13-alpine` (free plan, proprietary, D-64) | HTTPS on ngrok's static domain with ngrok's certificate, forwarded to `tunnel` |

### HTTPS with DuckDNS (profile `edge`, D-60)

Needs a **public IP** — the router's WAN address must equal the one `curl ifconfig.me` shows; behind the provider's
CGNAT (a WAN address in `100.64.0.0/10`) nothing from the internet reaches the machine — and TCP **80** and **443**
forwarded to it (on Windows also allowed in the firewall:
`New-NetFirewallRule -DisplayName "RentHub HTTP/HTTPS" -Direction Inbound -Protocol TCP -LocalPort 80,443 -Action Allow`).

1. Install Docker with the Compose plugin and clone the repository (e.g. to `/opt/renthub`).
2. Sign in at https://www.duckdns.org, create a subdomain and copy the token.
3. Create `.env` in the repository root (git-ignored, never commit it):

   ```properties
   STACK_URL=https://myrenthub.duckdns.org   # becomes APP_BASE_URL and S3_PUBLIC_URL (<STACK_URL>/photos)
   DOMAIN=myrenthub.duckdns.org
   DUCKDNS_TOKEN=...
   SESSION_COOKIE_SECURE=true
   S3_ACCESS_KEY=...            # any random values; SeaweedFS is configured from them
   S3_SECRET_KEY=...
   S3_SEED_PHOTOS=false         # no demo photos in production
   ADMIN_EMAIL=...              # the preset administrator (FR-2a)
   ADMIN_PASSWORD=...
   SMTP_HOST=...                # SMTP relay; SMTP_PORT, SMTP_USERNAME, SMTP_PASSWORD, SMTP_AUTH, SMTP_STARTTLS
   NOMINATIM_USER_AGENT=RentHub/1.0 (contact e-mail)
   PG_CONTAINER=renthub-postgres   # for backups: PostgreSQL container, database and role
   PG_DB=renthub
   PG_USER=renthub
   ```

   The database is the compose `postgres` (bound to `127.0.0.1:5433` only). To use an existing PostgreSQL server
   instead (D-47), set `STACK_DB_URL=jdbc:postgresql://host.docker.internal:5432/<db>`, `STACK_DB_USERNAME` and
   `STACK_DB_PASSWORD` (`host.docker.internal` is the host; on Linux PostgreSQL must listen on the Docker bridge address
   and `pg_hba.conf` must allow the Docker subnet). Flyway creates the tables on the first start, so the `public`
   schema must be empty then. Optional: `LOG_LEVEL` (INFO), `S3_BUCKET`, `CSP_IMG_SRC_EXTRA`, `BACKUP_DIR`,
   `RETENTION_DAYS` and every key from the configuration table above.
4. Issue the certificate once (the `acme` daemon renews it later):

   ```bash
   docker compose --profile edge run --rm acme --issue --dns dns_duckdns -d myrenthub.duckdns.org --server letsencrypt --dnssleep 60
   docker compose --profile edge run --rm acme --install-cert -d myrenthub.duckdns.org --ecc --key-file /certs/privkey.pem --fullchain-file /certs/fullchain.pem
   ```

5. Start: `docker compose --profile edge up -d --build`, check `docker compose --profile edge ps` (backend `healthy`)
   and open the site from outside the network (e.g. a phone on mobile data; many routers cannot reach their own
   public address from inside). Stop: `docker compose --profile edge stop`.
6. Update: `git pull`, then the same `up -d --build`; Flyway applies new migrations on start.

### HTTPS through ngrok (profile `tunnel`, D-64)

The same stack without a public IP or any router/firewall changes: the ngrok agent connects out and serves
`https://<your-domain>.ngrok-free.app`. ngrok terminates TLS with its own certificate, so no `acme`, `duckdns`,
`DOMAIN` or certificate is needed.

1. In the ngrok dashboard copy the authtoken and your free static domain.
2. In `.env` (the rest as in the DuckDNS steps above, without `DOMAIN` and `DUCKDNS_TOKEN`):

   ```properties
   NGROK_AUTHTOKEN=...
   NGROK_DOMAIN=truly-concise-rabbit.ngrok-free.app
   STACK_URL=https://truly-concise-rabbit.ngrok-free.app   # APP_BASE_URL and S3_PUBLIC_URL (<STACK_URL>/photos)
   SESSION_COOKIE_SECURE=true
   ```

3. Start: `docker compose --profile tunnel up -d --build`; logs of the agent: `docker compose --profile tunnel logs
   ngrok`. Stop: `docker compose --profile tunnel stop`.

Free-plan limits: a browser's first visit (also from an e-mail link) shows ngrok's warning page («Visit Site» once),
and the monthly traffic and request quotas are small (photos and videos use them up quickly). Run either this or
the `edge` profile, not both: `STACK_URL` names one public address.

Without a domain and certificate, `docker compose --profile app up -d --build` serves the same stack over plain HTTP
(`STACK_URL=http://<host>`, `SESSION_COOKIE_SECURE=false`).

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

## Git workflow

`main` (releases) ← `develop` (integration) ← `feature/<name>`. Conventional Commits with FR/NFR references.
See `CLAUDE.md` §1.4.
