# Viva notes

## DSA

**Why use an inverted index?** A term locates candidate pages directly. A scan would inspect every page for each request.

**How does phrase matching avoid false matches?** Positions belong to one version and page. Every next word must occur at the next position, including stop words.

**Why a heap?** With H candidates and K displayed pages, O(H log K) maintains the best K without sorting every candidate.

**Why floor IDF?** Adding one to DF can produce a nonpositive logarithm. A small positive floor keeps frequent matches useful.

**What does a synonym lose?** Some accounting labels differ by issuer or scope. Expansion helps recall but can reduce precision. Quotes search original word sequences.

## DBMS

**Why separate filings, documents and versions?** One logical period can have multiple immutable revisions. The active pointer changes atomically while old source links remain stable.

**How do you prevent duplicate versions?** Hash the bytes, scope uniqueness to the document and enforce a database unique key in addition to process-level guards.

**Is the entire design in 3NF?** Core facts are separated by dependency. Derived DF and counters, delimited positions and repeated reference keys are documented exceptions.

**What does EXPLAIN prove?** It shows an optimizer plan with estimates. Runtime still needs measurement.

## Operating systems

**Is this a multiprocess engine?** The academic title is Multiprocess Search Engine. Its implementation uses a multithreaded Java process with a separate MariaDB server. Workers share memory.

**Why a bounded queue?** Slow consumers apply backpressure. Per-company lanes serialize known submissions.

**Why two locks?** A short exclusive index update protects sorted arrays, while concurrent searches share the read lock. Database transactions protect durable state.

**Can a filesystem move roll back with SQL?** No. Atomic move prevents partial reads. Recovery must account for files published before a database commit.

## Web and accounting

**Why server sessions?** One server can invalidate a session on logout. BCrypt protects stored passwords. CSRF tokens protect browser writes.

**How does page navigation work?** The browser uses an authenticated PDF URL with a page fragment. The API serves byte ranges. Page rendering depends on the native PDF viewer.

**How do you handle missing values?** Missing data stays unavailable. A valid zero is kept. Zero denominators or unmatched inputs yield N/A. Growth uses the absolute prior value.

**When should the extractor decline a number?** When the heading, unit, basis, row label or period cannot be established. OCR and bank-specific interpretation are outside this version.
