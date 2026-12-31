# Development notes

GitHub records December 30, 2026 (UTC) as the creation date of this repository. Earlier commit dates include reconstructed milestones and cannot establish the original development timeline.

Earlier work logs refer to “Agent 2.” The [documentation change](https://github.com/MohitDesabathina/investment-portfolio-api/commit/bba6aefe7193ade02b3b17e0c95753e4e6a1e954) preserves the original wording in its diff. That label does not identify the author of individual code changes.

OpenAI Codex assisted with documentation and CI configuration. See the [workflow](.github/workflows/ci.yml) for the checks it runs and [GitHub Actions](https://github.com/MohitDesabathina/investment-portfolio-api/actions/workflows/ci.yml) for results by commit. The [benchmark notes](BENCHMARK.md) describe the available measurements.

## Historical log

The entries below retain the original build notes. Pending tasks, local paths and packaging results reflect those runs. Some referenced files are outside this repository. Follow the [README](README.md) for current instructions.

# IMPLEMENTING | New app. Approval row inspected. Next verify core workflow.
Bootstrap Maven package -DskipTests exit 0 38.215s evidence/bootstrap.log. Kotlin 2.4.21 core, SQL history and tests implemented. Next full test and audit.
Maven -B -ntp -Dfull=true verify 6/6 passed 41.066s evidence/full.log. Portfolio replay p50 4.6609ms. OSV 195 JARs 5 findings. Next probe lot and restart handling.
probe.ps1 launcher exit 0 17.958s and 11.131s. Keyboard test exit 1 at internal date segment. Corrected hidden lot label and date focus-within outline. Verify computed visible outline through native date segments, repeat screenshots.
setup.bat online in .runtime/online-52977/online.log exit 0 51.618s 590 hashes. Corrected probe.ps1 15.360 and 8.761s exit 0. Removed redundant Kotlin assertion per compiler warning. cache-test.ps1 rejected missing and modified artifacts. setup.bat offline exit 0. Both themes visually inspected. node ../../.tools-reverse/keyboard25.cjs exit 0 evidence/key.log. Next clean release.
 
## VERIFYING | independent audit pending
Fast 5 enabled passed. Full 6 passed. Verified ZIP files and version 5 state on two launches including NAV 1074000, realized 5000. No independent score.
Windows Lite via pwsh -NoProfile -File release.ps1 in .release/ccb1320/Test é. Live STATUS updated after packaging. See FAANG-REVIEW-DRAFT.md for limitations.
setup .\setup.bat offline exit=0 seconds=27.8960789
fast .\verify.bat fast exit=0 seconds=35.899113
full .\verify.bat full exit=0 seconds=36.8655464
launcher powershell -NoProfile -ExecutionPolicy Bypass -File probe.ps1 -Capture target exit=0 seconds=25.1329388
Both ZIPs SHA-256 09EBA4DBFBED904C8942FFC1FA8B1B55DCCDCEA0E35706379CAB455B783F2E3D
Unchanged source manifest SHA-256 1754A74538C5DDB070E2D741B551054987686934424E1FF0EFCE36E4EF962A17
The original ZIPs and TRANSFER.sha256 predate these changes.
