# Lotbook · Investment Portfolio API

Rebuild cash, share lots and portfolio value from a stream of synthetic trades and corporate actions. A version check protects concurrent updates, and historical queries let you inspect a valuation before and after a split.

[Implementation](src/main/java/invest/Portfolio.kt) · [Tests](src/test/java/invest/ReconciliationTest.java) · [Architecture](ARCHITECTURE.md) · [Benchmark](BENCHMARK.md) · [CI runs](https://github.com/MohitDesabathina/investment-portfolio-api/actions/workflows/ci.yml)

[Regression test](https://github.com/MohitDesabathina/investment-portfolio-api/blob/93cb364bc5741b611efc24f90fb5a64de959565d/src/test/java/invest/ReconciliationTest.java#L69) · After partial disposals, realized and remaining cost basis must account for the original lot.

> **Project history.** Published on GitHub in December 2026. The commit history includes reconstructed milestones. [Development notes](STATUS.md) explain the dates and the scope of the tests.

Synthetic data for a trusted local workstation. Keep the database and API private. No user authentication.

## Local workflow
Use Temurin 21.0.13.1+2 via JAVA_HOME or .runtime/jdk. On Windows run setup.bat, verify.bat fast, verify.bat full, then run.bat. Open the loopback port printed by Tomcat. Stop with Ctrl+C. The first setup fetches Maven 3.9.11 and locked dependencies from Maven Central. Supply offline to setup with the verified .runtime/m.zip and .runtime/repo caches. The Maven wrapper always works offline. For a failed checksum, preserve the suspect cache and build from a fresh copy.
On macOS use sh setup.sh, sh verify.sh fast, sh verify.sh full and sh run.sh. macOS not runtime-verified. Native platform coverage depends on the locked database binaries. Windows Lite is the target platform. Docker support is unverified.

The embedded server uses .runtime/data. Back up the directory after shutdown. Preserve the original if startup fails. Check for another instance and restore a known good copy separately. Never force a lock open. Test databases are separate. Reproduce Windows packaging with pwsh -NoProfile -File release.ps1 from a Git working tree with JAVA_HOME set, Git, Edge and PowerShell 7 available. The source archives omit runtime and private logs.

The initial account contains 1,000,000 USD cents on 2024-01-01. All activity uses synthetic prices. Choose SUN for USD or OAK for EUR. Buy two lots, sell from the second by entering its ID, then enter a two-for-one split. The lot basis remains unchanged across a split. DIVIDEND pays cents per share into cash. MARK sets the current unit price. DEPOSIT adds external USD cash, using SUN as the currency selector and zero shares. No withdrawals, borrowing, short sales or live quotes.

See /openapi.json. GET /api/state returns the latest version. POST /api/events with X-Lab set to local and the full JSON body
```json
{"version":0,"day":"2024-01-01","side":"BUY","ticker":"SUN","shares":10,"cents":10000,"fx":10000,"lot":0}
```
Use zero shares for cash flows and marks. SPLIT uses zero cents and shares of 2–10 as the factor. Use nondecreasing dates. fx is USD per local unit scaled by 10,000. lot zero uses FIFO. A positive lot ID restricts the entire sale to that lot. With a stale version expect HTTP 409. Reload the statement before deciding to submit again.
Optional Docker PostgreSQL uses INVEST_PG_PASSWORD and docker compose up -d. Set INVEST_PG_PORT to the loopback host port from docker compose port postgres 5432. Version tag only. Full suite exercises embedded PostgreSQL. This simulator omits jurisdiction-specific rules and should not be used for filing or trading.

## Account statements and portfolio returns
Use View version to inspect a read-only statement. Version 0 is opening cash. GET /api/state?version=2 replays two accepted events. GET /api/events?version=2&before=2&limit=1 returns the newest event in that snapshot. Pass nextBefore as the exclusive cursor. Use Load latest to resume recording. Export records the statement and visible event page in JSON.

Contributions include opening cash. P&L equals realized gains plus unrealized gains plus dividends. The checks independently reconstruct cash, remaining basis and NAV. Fractional split prices retain a denominator until a new mark or trade reprices that ticker, so multiply from the authoritative position value rather than the rounded display mark. A split can display a zero-cent unit price without erasing the position. FX conversion remains half-up to cents per unit. Legacy activity is replayed using corrected valuation semantics. Historical estimates can change where the old algorithm rounded a split.

The database must allow the revision table and a statement trigger on history. Repeat reads match the committed head and revision. Every snapshot checks the event count and range, and every read returns an isolated copy. Pagination is version-pinned. This simulator assumes one trusted database and does not certify historical authenticity.
