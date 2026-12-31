# Current statement reads

The [CI workflow](.github/workflows/ci.yml) measures the following operation on a shared GitHub runner.

**Read a statement repeatedly with caching enabled** · 200 samples from `target/hot.csv`.

Open a successful [workflow run](https://github.com/MohitDesabathina/investment-portfolio-api/actions/workflows/ci.yml) to see p50, p95 and p99 in milliseconds. The summary sorts nanoseconds and takes one-based rank `ceil(n × p / 100)`. The measurement step also prints the numeric samples in its log. Timing varies with runner load. The check validates the sample count and format, without a latency threshold.

## Historical workstation results

The original raw files are unavailable in this checkout. The figures below describe a separate run and cannot be verified from the new CI timings.

Windows x64, Core i5-12500T, Temurin 21.0.13.1+2. PortfolioTest.load seeds a purchase plus 2,000 synthetic market marks in embedded PostgreSQL 14.25. The historical report described JDBC history fetch, Kotlin replay and statement computation for 200 sequential reads, verifying the final NAV each time. Same-day input exercises the undefined IRR branch. No HTTP or concurrent clients.

New runs write samples to `target/hot.csv` (elapsed nanoseconds). Sorted nearest ranks for 200 samples give p50 4.6609 ms, p95 10.7245 ms and p99 14.4513 ms. Single shared workstation run, local services only.

The current `Portfolio.read()` checks the revision stamp and can reuse a cached book for the same head. The 200 calls include the first read. Later reads need not replay all 2,001 events. Do not use the historical timings as a cost estimate for 200 uncached replays.

## Reproduce locally

After setup, run `verify.bat full` in the project root on Windows. The CSV is generated locally. The original run’s `evidence/hot.csv` is absent from this checkout, so the reported figures are historical and cannot be recomputed from the repository alone. To check a new run, sort the nanoseconds, select one-based ranks `ceil(n × p / 100)` for p = 50, 95 and 99, and divide by 1,000,000 for milliseconds.
