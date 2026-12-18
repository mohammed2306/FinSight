# Ten-minute demonstration

Use an empty **finsight_test** database and a separate storage directory. Set DB_URL to jdbc:mariadb://127.0.0.1:3306/finsight_test and STORAGE_ROOT to a fresh local folder. The three PDFs in tests contain TEST numbers only. Never mix them with real company analytics. For a visibly separate demonstration, create two companies named DEMO Alpha and DEMO Beta with symbols DEMOA and DEMOB and industry DEMO.

| Time | Action |
|---|---|
| 0–1 | Sign in as admin. Check that the empty dashboard shows no reports. Add the two DEMO companies. |
| 1–2 | In Ingestion Center upload tests/TEST-original.pdf for DEMOA, FY2026-27, Q2, QUARTERLY_RESULT. Open the job and watch its stages. |
| 2–3 | Copy the same file to inbox/DEMOA_Q2_FY2026-27.pdf. Scan inbox. Explain the duplicate and verify only one version exists. |
| 3–4 | Search for `"cash flow" AND operating`. Open page 2. Compare extracted text with the PDF. Search `PAT` to find net profit. |
| 4–5 | Try `Show DEMOA revenue in Q2 FY27`. Check the interpreted period and source page. The TEST table specifies 120 crore and 100 crore in the prior quarter. |
| 5–6 | Upload tests/TEST-comparison.pdf for DEMOB using the same period and type. Compare consolidated revenue. Point to both source links and the unavailable YoY denominator. |
| 6–7 | Upload tests/TEST-revised.pdf for DEMOA under the same filing. Search `uniqueoriginal` only for automated journey fixtures. For the bundled PDFs use `original` then enable old versions to see version 1. Search `revised` for version 2. |
| 7–8 | In the viewer verify a metric against its evidence. Correct a TEST value and inspect the audit log. Reindex and confirm search still works. |
| 8–9 | Give an ambiguous TEST copy a neutral inbox name. Inspect NEEDS_REVIEW and assign the filing. Check worker count, queue and index pages. |
| 9–10 | Create a USER, sign out, and log in as the reader. Show that administration is hidden. Explain the index, version transaction and plan comparisons. |

For real data, start with an empty dedicated database and storage. Use permitted reports. Compare every accepted value with its page, heading, unit, basis and period. Record false positives, misses and unsupported layouts separately. A successful text search does not verify metric accuracy.
