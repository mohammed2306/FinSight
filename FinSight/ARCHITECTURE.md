# Architecture and failure handling

One local Spring Boot process serves the React bundle, JSON API and authenticated PDF streams. MariaDB holds durable metadata, text, metrics, posting lists, jobs and audit history. A Java server session avoids JWT storage and revocation. Spring Security enforces roles, HTTP-only SameSite cookies and CSRF tokens. PDF frames are allowed from the same origin. The Vite proxy keeps development same-origin.

```mermaid
flowchart TD
  I[Inbox WatchService] --> P[Single discovery executor]
  U[Upload / manual scan] --> P
  C[Corpus events] --> P
  P --> Q[Bounded FIFO queues]
  Q --> W[Fixed workers]
  W --> S[Stable file and PDF validation]
  S --> H[SHA-256 and reserve version]
  H --> F[Atomic corpus publication and archive]
  F --> E[PDFBox pages and metric rules]
  E --> T[Token positions]
  T --> D[(MariaDB transaction)]
  D --> M[Write lock and memory update]
  M --> R[Concurrent readers]
  R --> A[Spring API and React]
```

## Working through a file

The producer records job items and calls put on bounded queues with capacity 32 each. A full lane blocks discovery. The API already returned a job ID. Each worker checks size and modification time twice before copying. The configured delay starts at two seconds. Uploads already finished in temp skip that delay. Stability checking happens after queue admission so a slow copy does not block every producer. Ambiguous files can require page extraction before reservation.

The inbox convention is SYMBOL_Q2_FY2026-27.pdf. Replace SYMBOL with a real active symbol. Annual and half-yearly reports use the closing quarter plus ANNUAL_REPORT or HALF_YEARLY. The first page can supply a name, alias, quarter or FY. Multiple matches require assignment. An assignment copies the preserved source to a new filing and retires the unassigned record. Choose the correct metadata when uploading. A company-only scan requires an identifiable filename or folder.

Storage uses inbox, temp, corpus, archive and logs. The corpus path is SYMBOL/FY/Qn/SYMBOL_Qn_FY_Type_vN.pdf. A UUID prefix avoids colliding with an existing file. Only authenticated report IDs are used for downloads. Removing an inbox file leaves published data intact. Corpus deletion sets file_missing. A changed known corpus file is preserved, the prior hash is restored from archive and the revision is ingested. Avoid editing corpus directly. Temporary snapshots and archives accumulate by design. Monitor disk space.

## Concurrency and recovery

- One processor per lane preserves FIFO for known companies. Unknown inputs use filename hashing. A concurrent pending-path set coalesces overlapping events. A synchronized reservation plus unique document/hash and document/version constraints guards duplicate submissions.
- Lock order is reservation or commit monitor, then database transaction. Once the transaction returns, the library refreshes changed versions under a fair read/write lock. Searches acquire only the read lock. No queue wait occurs while holding the index lock. PDF extraction and tokenization run outside it.
- The commit covers page insertion, metrics, posting batches, active version pointer, supersession, DF and index version. The file move and DB are separate resources. A crash between publication and reservation can leave an orphan. Preserve files and inspect before a manual rescan.
- Worker and job writes use SQL status predicates, revision increments and serialized completion. Job and version JPA entities have @Version, but direct JDBC mutations do not use Hibernate optimistic locking.
- Cancel leaves running files alone. Failed or interrupted items can be retried. On startup, unfinished jobs become INTERRUPTED, persisted postings reload and INDEXING versions are submitted for recovery. Graceful shutdown closes the watcher and gives the worker pool 15 seconds. State with no recorded job item requires a manual scan.
- No automatic periodic scan runs. Directory overflow triggers reconciliation. Dashboard polling reads job state only. File changes while the same path is pending can be coalesced. Rescan after large copy operations.

This teaching implementation keeps texts and postings in RAM. DF recalculation and some refresh operations scan the whole index. Use small corpora, trusted PDFs and one local instance. There is no distributed lock, OCR, antivirus service or automatic external downloader.
