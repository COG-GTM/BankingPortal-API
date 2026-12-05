# Architecture

BankingPortal-API is one Spring Boot 3.3 application (Java 17) that serves two very different audiences:

- **Auth / banking API**: the JWT-protected REST API used by the [Banking Portal UI](https://github.com/abhi9720/BankingPortal-UI) (registration, login with password or OTP, password reset, accounts, PIN, deposits, withdrawals, transfers, transactions, dashboard).
- **Public-site BFF** (`com.webapp.bankingportal.site`): an unauthenticated backend-for-frontend under `/api/site` that aggregates a fictional public bank home page and runs a credit simulator. It was added in this fork and is not part of the upstream project.

Both share the JVM, the Spring Security filter chain and the MySQL database, but the BFF has its own thread pool, its own Caffeine caches and its own exception handler.

![Architecture diagram](architecture.svg)

The diagram source is [`architecture.dot`](architecture.dot) (Graphviz). After editing it, re-render both images:

```sh
dot -Tsvg docs/architecture.dot -o docs/architecture.svg
dot -Tpng -Gdpi=110 docs/architecture.dot -o docs/architecture.png
```

## Request entry and security

`WebSecurityConfig` builds a stateless filter chain (no HTTP session, CSRF off). `JwtAuthenticationFilter` runs before the username/password filter:

- No `Authorization` header: the request passes through unauthenticated, and the URL rules decide.
- A header that does not start with `Bearer `: rejected with 401.
- A bearer token: validated by `TokenService` (signature, expiry, and that the token is still stored in the `token` table, so logout invalidates it), then the user is loaded into the security context.

Routes permitted without a token (`PUBLIC_URLS`): `/api/users/register`, `/api/users/login`, `/api/users/generate-otp`, `/api/users/verify-otp`, the three `/api/auth/password-reset*` routes, Swagger UI and `/v3/api-docs/**`, `/actuator/**`, and **`/api/site/**`**. `OPTIONS` requests (CORS preflights) are permitted on every path, and Spring Security's `LogoutFilter` answers `/logout` (where `/api/users/logout` redirects after revoking the token) before the authorization rules. Everything else needs a valid JWT.

## Auth / banking API

| Controller | Base path | Purpose |
|---|---|---|
| `UserController` | `/api/users` | register, login, OTP generate/verify, update user, logout |
| `AuthController` | `/api/auth` | password reset by OTP |
| `AccountController` | `/api/account` | PIN check/create/update, deposit, withdraw, fund transfer, transactions |
| `DashboardController` | `/api/dashboard` | user and account details |

Services persist through Spring Data JPA repositories to MySQL (users, accounts, transactions, tokens, OTP info, password-reset tokens). Supporting pieces:

- **Email and geolocation**: `EmailService` (Spring Mail over SMTP) and `GeolocationService` (an external IP geolocation API at `geo.api.url`) run on Spring's default `@Async` executor; a password login (`/api/users/login`) sends a notification email with the caller's location (OTP login does not).
- **Caffeine `CacheManager`** (`CacheConfig`): registers only the `otpAttempts` cache (15 min, 100 entries). `AccountController`'s PIN create/update, deposit, withdraw and fund-transfer endpoints are annotated `@Cacheable("idempotency")`, but that cache is not registered, so on current `main` those calls fail with `Cannot find cache named 'idempotency'`.
- **Redis** (`RedisConfig`, `CacheService`): a `RedisTemplate` with JSON values for keys defined in `CacheKeyType`, configured by `spring.data.redis.*` (default `localhost:6379`). No controller or service calls `CacheService` yet, so Redis is only exercised by its own tests; Actuator's Redis health check still makes `/actuator/health` report DOWN when Redis is unreachable.

## Public-site BFF

### Endpoints

| Endpoint | Returns | `Cache-Control` |
|---|---|---|
| `GET /api/site/home?segmento=varejo\|prime\|empresas` (default `varejo`) | banners, shortcuts, top 8 offers, reference rates, simulator defaults | `public, max-age=30` |
| `GET /api/site/simulador?modalidade=pessoal\|consignado\|veiculo&valor=<R$>&prazo=<meses>` (defaults `pessoal`, `10000`, `24`) | Price-table installment schedule, IOF and total paid | `public, max-age=300` |
| `GET /api/site/banners/{id}/texto-legal` | the banner's legal text as `text/plain` | `public, max-age=3600` |

Every successful response carries `X-Db-Queries` (SQL statements issued while the controller handles the request, counted by the Hibernate `StatementInspector` `QueryCounter`, reset at the start of the handler, so queries made earlier by `JwtAuthenticationFilter` for a request that sends a bearer token are not included) and `Server-Timing: app;dur=<ms>` (error responses from `SiteExceptionHandler` do not). `SitePerformanceConfig` adds a shallow ETag filter on `/api/site/*` (weak ETags, so `If-None-Match` with the current ETag returns 304; a stale ETag gets the new body with 200, or 404 for a legal-text banner that is no longer active) and turns on server-wide gzip (every JSON response over 1 KB, auth API included, for clients that send `Accept-Encoding: gzip`) unless `server.compression.*` is already set. `SiteExceptionHandler` applies only to `SiteController` and turns bad parameters into 400s and unknown errors into a generic 500 body.

### Home aggregation

`SiteHomeService.getHome(segment)` rejects unknown segments with 400, then returns the cached home for that segment or builds it:

1. Starts three calls on `SiteDownstreamPool`, each with a 2 s timeout: reference rates (through `SiteCaches`), live campaign codes from `BannerCmsClient`, and the offer ranking from `OffersEngineClient`.
2. On the request thread, reads shortcuts (`site_product`), then the active banners for the returned campaigns, then the segment's offers for the top 8 ranked codes, keeping the ranking order.
3. Joins the futures and returns `HomeResponse`.

So a cold home costs about the slowest downstream (offers, about 260 ms) plus the offers query: the shortcuts query runs while the downstream calls are in flight and the banners query once the faster CMS call returns. It issues three SQL queries in total; a warm home is a cache hit with zero queries.

### Simulated downstreams

`RatesClient` (core banking reference rates: Selic, CDI, IPCA), `BannerCmsClient` (marketing CMS) and `OffersEngineClient` (offer ranking) are in-process stand-ins for remote services. They return fixed fictional data after a `Thread.sleep` from `SimulatedLatency`: base latency ±20% jitter, and 5% of calls have that jittered delay doubled (up to 2.4 times the base). Base latencies are configurable:

| Property | Default |
|---|---|
| `site.downstream.rates-latency-ms` | 220 |
| `site.downstream.cms-latency-ms` | 180 |
| `site.downstream.offers-latency-ms` | 260 |

The tests set all three to 0.

### Thread pool

`SiteDownstreamPool` owns a `ThreadPoolTaskExecutor` (`site-downstream-*`, 32 core / 64 max threads, queue 500). It is deliberately not an `Executor` bean, so Spring's `@Async` executor used for email and geolocation stays separate and slow downstreams cannot starve it (or the reverse). Two paths share neither pool: the background reference-rates refresh in `SiteCaches` runs on Caffeine's default executor (`ForkJoinPool.commonPool()`), and the login notification schedules its email step there too (`thenComposeAsync` / `exceptionallyComposeAsync` with no executor), so a slow rates refresh and the email step compete for the common pool.

### Caches

All BFF caches are Caffeine caches in `SiteCaches`, local to the JVM:

| Cache | Key | Policy | Loaded from |
|---|---|---|---|
| home responses | segment | 30 s, 16 entries | `SiteHomeService` build |
| simulation responses | modality \| amount \| term | 5 min, 5,000 entries | `CreditSimulatorService` |
| reference rates | single | refresh after 5 min, expire after 30 min | `RatesClient` |
| credit modalities | single | 10 min | `site_credit_modality` table |
| IOF rules | single | 1 h | `site_iof_rule` table |

`site.cache.responses.enabled=false` turns off the two response caches (useful to benchmark the uncached path); the reference-data caches stay on.

### Credit simulator

`CreditSimulatorService.simulate(modality, amount, term)` lowercases the modality and rounds the amount to cents before building the cache key, checks the amount and term against the modality's limits (400 when out of range or unknown), then computes a Price-table (constant installment, except the last one, which pays off whatever balance the cent rounding left and can differ from the others) schedule at a monthly rate of the monthly-equivalent CDI (from the cached reference rates) plus the modality's `monthlySpread`, the daily IOF per installment (rate by `site_iof_rule` day band, days capped), plus a fixed IOF charged once on the principal. The fixed IOF is included in the IOF total and in the total paid (installments plus IOF total), but not in the installment rows. Values are rounded to cents before they are summed.

### Seed data

`SiteDataSeeder` is an `ApplicationRunner` that, when `site_product` is empty, inserts fictional products, banners, per-segment offers with tags, the `pessoal` / `consignado` / `veiculo` credit modalities and the IOF day bands. It never runs again once data exists, so edit those tables to change the demo content, or delete all rows from the `site_*` tables to re-seed (with `DELETE`, since MySQL refuses `TRUNCATE` on a table other tables reference; children first because of the foreign keys: `site_offer_tag`, `site_offer`, then `site_product`, `site_banner`, `site_credit_modality`, `site_iof_rule`) and restart the app, since the seeder only runs at startup. Wait for the `Started Bankingportal` log line before sending requests: a request that arrives before the seeder commits can cache an empty home for 30 s and an empty modality list for 10 min, and the simulator answers 400 until that cache expires. The check is only on `site_product`: emptying other tables alone leaves them empty, and emptying products while keeping the credit modalities makes the re-seed insert duplicate modality codes and startup fail.

### Benchmark

`scripts/site_bff_bench.py` (Python 3, standard library only) drives a running app at `http://localhost:8180` by default: it times one first request per endpoint (a cache miss only on a freshly started app, since it uses fixed inputs and does not clear the caches), warms up with a mix of both endpoints, then measures home requests and simulator requests in separate batches with gzip and reports p50/p95/p99 latency, mean response size and mean `X-Db-Queries` per endpoint.

```sh
python3 scripts/site_bff_bench.py -n 400 -c 8 --json out.json
```
