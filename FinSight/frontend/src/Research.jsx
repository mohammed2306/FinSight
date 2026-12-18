import React, { useState, useEffect } from "react";
import {
  Link,
  useParams,
  useSearchParams,
  useNavigate,
} from "react-router-dom";
import {
  get,
  send,
  msg,
  fields,
  Table,
  Badge,
  Heading,
  Select,
  View,
  useData,
  Period,
  reportCols,
  metricCols,
  Action,
  base,
  period,
} from "./kit";
export function SearchPage({ companies }) {
  const [sp] = useSearchParams();
  const initialQ = sp.get("q") || "";
  const [q, set] = useState(initialQ),
    [params, run] = useState(
      initialQ ? new URLSearchParams({ q: initialQ }).toString() : "",
    ),
    [page, jump] = useState(0),
    [options, list] = useState([]);
  const result = useData(params && "/search?" + params + "&page=" + page);
  useEffect(() => {
    let live = true;
    let prefix = q.split(/\s+/).pop();
    const timer = setTimeout(() => {
      if (prefix)
        get("/search/suggestions", { prefix })
          .then((r) => {
            if (live) list(r);
          })
          .catch((e) => console.warn(msg(e)));
      else list([]);
    }, 200);
    return () => {
      live = false;
      clearTimeout(timer);
    };
  }, [q]);
  function search(e) {
    e.preventDefault();
    jump(0);
    run(new URLSearchParams(fields(e)).toString());
  }
  return (
    <>
      <Heading title="Search" />
      <section>
        <form onSubmit={search}>
          <div className="row">
            <input
              className="wide"
              list="terms"
              placeholder="Search e.g. TCS revenue, Reliance net profit, Wipro expenses, EBITDA, debt…"
              name="q"
              value={q}
              onChange={(e) => set(e.target.value)}
              required
              maxLength={500}
            />
            <datalist id="terms">
              {options.map((t) => (
                <option key={t} value={q.replace(/\S+$/, t)} />
              ))}
            </datalist>
            <button className="primary">Search</button>
            {params && (
              <button
                type="button"
                onClick={() => {
                  set("");
                  run("");
                }}
              >
                Clear
              </button>
            )}
          </div>
          <div className="row">
            <Period companies={companies} />
          </div>
        </form>
      </section>
      {params && (
        <View state={result}>
          {(r) => {
            const reports = r.reports || [];
            return reports.length === 0 ? (
              <section>
                <h2>No matching reports found</h2>
                <p>
                  No indexed reports matched your query. Try different keywords
                  or clear filters.
                </p>
              </section>
            ) : (
              reports.map((rep) => (
                <section key={rep.id}>
                  <div className="bar">
                    <div>
                      <h2>
                        {rep.name || rep.symbol || "Unassigned"} ·{" "}
                        {rep.title || rep.file_name}
                      </h2>
                      <small>
                        {period(rep)} ·{" "}
                        {rep.report_type?.replaceAll("_", " ") || "Report"} ·{" "}
                        Score {(rep.topScore ?? 0).toFixed(2)}
                      </small>
                    </div>
                    <Link
                      className="primary"
                      to={
                        "/report/" +
                        rep.id +
                        (rep.matchingPages?.[0]?.page?.number
                          ? "?page=" + rep.matchingPages[0].page.number
                          : "")
                      }
                    >
                      Open PDF
                    </Link>
                  </div>
                  {rep.metrics?.length > 0 && (
                    <div className="row">
                      {rep.metrics.map((m, idx) => (
                        <span key={idx} className="badge good">
                          {m.metric_code}: {m.value} {m.currency} {m.unit} (p.
                          {m.source_page})
                        </span>
                      ))}
                    </div>
                  )}
                  {rep.matchingPages?.map((h) => (
                    <article key={h.page.number}>
                      <Link
                        to={"/report/" + rep.id + "?page=" + h.page.number}
                      >
                        Page {h.page.number}
                      </Link>{" "}
                      · Score {h.score.toFixed(3)}
                      <p>
                        {h.before}
                        <mark>{h.match}</mark>
                        {h.after}
                      </p>
                    </article>
                  ))}
                </section>
              ))
            );
          }}
        </View>
      )}
    </>
  );
}
function periodOf(p) {
  return [p.quarter, p.fy, p.type].join(" · ");
}
export function Reports({ companies, admin }) {
  const [sp] = useSearchParams();
  let [filter, set] = useState(
      sp.get("company")
        ? new URLSearchParams({ company: sp.get("company") }).toString()
        : "",
    ),
    [page, jump] = useState(0);
  let state = useData("/reports?" + filter + "&size=30&page=" + page);
  return (
    <>
      <Heading title="Report library" />
      <section>
        <form
          className="row"
          onSubmit={(e) => {
            e.preventDefault();
            set(new URLSearchParams(fields(e)).toString());
            jump(0);
          }}
        >
          <Period companies={companies} />
          <Select
            blank="All providers"
            name="provider"
            items={["BSE", "COMPANY_IR", "NSE", "UPLOAD", "INBOX"]}
          />
          <Select
            blank="Any status"
            name="status"
            items={[
              "INDEXED",
              "NEEDS_REVIEW",
              "SUPERSEDED",
              "FAILED",
              "INDEXING",
            ]}
          />
          <button className="primary">Filter</button>
        </form>
        <View state={state}>
          {(rows) => (
            <>
              <Table
                rows={rows}
                cols={{
                  ...reportCols,
                  Provider: (r) => r.source_name || "LOCAL",
                  Pages: "page_count",
                  Size: (r) =>
                    r.size_bytes
                      ? Math.round(r.size_bytes / 1024) + " KB"
                      : "N/A",
                  Actions: (r) => (
                    <div className="row">
                      <Link to={"/report/" + r.id}>View PDF</Link>
                      <a href={base + "/reports/" + r.id + "/file"} download>
                        Download
                      </a>
                    </div>
                  ),
                }}
              />
              <div className="row">
                <button disabled={!page} onClick={() => jump(page - 1)}>
                  Previous
                </button>
                Page {page + 1}
                <button
                  disabled={rows.length < 30}
                  onClick={() => jump(page + 1)}
                >
                  Next
                </button>
              </div>
            </>
          )}
        </View>
      </section>
    </>
  );
}
function Extract({ id, n }) {
  let state = useData("/reports/" + id + "/pages/" + n),
    [q, set] = useState("");
  return (
    <View state={state}>
      {(r) => (
        <>
          <input
            placeholder="Find on this page"
            value={q}
            onChange={(e) => set(e.target.value)}
          />
          <pre>
            {q
              ? r.text
                  .split(
                    new RegExp(
                      "(" + q.replace(/[.*+?^$()|[\]\\]/g, "\\$&") + ")",
                      "gi",
                    ),
                  )
                  .map((s, i) => (i % 2 ? <mark key={i}>{s}</mark> : s))
              : r.text}
          </pre>
        </>
      )}
    </View>
  );
}
export function Viewer({ admin, companies }) {
  const { id } = useParams(),
    [query, jump] = useSearchParams(),
    navigate = useNavigate();
  const n = Math.max(1, Number(query.get("page")) || 1),
    [zoom, set] = useState(100),
    [rev, reload] = useState(0);
  const path = "/reports/" + id,
    state = useData(path, 0, rev),
    versions = useData(path + "/versions");
  async function review(r, correct) {
    let body = {};
    if (correct) {
      let v = prompt("Correct value in " + r.unit, r.value);
      if (v === null) return;
      if (!v.trim() || !Number.isFinite(+v)) throw Error("Enter a number");
      body.value = v;
    }
    await send("/admin/metrics/" + r.id, body, "patch");
    reload(rev + 1);
  }
  return (
    <View state={state}>
      {(r) => (
        <>
          <Heading title={(r.symbol || "Unassigned") + " · " + period(r)}>
            <a className="primary" href={base + path + "/file"} download>
              Download PDF
            </a>
          </Heading>
          <section>
            <div className="bar">
              <b>
                {r.file_name} · v{r.version_no}
              </b>
              <Badge value={r.file_missing ? "FILE_MISSING" : r.status} />
              {admin && r.is_active && (
                <Action
                  onClick={async () => {
                    await send(path + "/reindex");
                    navigate("/ingest");
                  }}
                >
                  Reindex
                </Action>
              )}
            </div>
            {r.reason && <p>{r.reason}</p>}
            {admin && !r.company_id && r.status === "NEEDS_REVIEW" && (
              <form
                className="row"
                onSubmit={async (e) => {
                  e.preventDefault();
                  try {
                    await send(path + "/assign", fields(e), "patch");
                    navigate("/ingest");
                  } catch (err) {
                    alert(msg(err));
                  }
                }}
              >
                <Period companies={companies} upload />
                <button>Assign filing</button>
              </form>
            )}
          </section>
          {!r.file_missing && (
            <section>
              <div className="row">
                <button disabled={n <= 1} onClick={() => jump({ page: n - 1 })}>
                  Previous
                </button>
                Page{" "}
                <input
                  type="number"
                  min="1"
                  max={r.page_count}
                  value={n}
                  onChange={(e) =>
                    jump({ page: Math.min(r.page_count, +e.target.value || 1) })
                  }
                />{" "}
                of {r.page_count || "N/A"}
                <button
                  disabled={n >= r.page_count}
                  onClick={() => jump({ page: n + 1 })}
                >
                  Next
                </button>
                <button onClick={() => set(Math.max(50, zoom - 25))}>−</button>
                {zoom}%
                <button onClick={() => set(Math.min(300, zoom + 25))}>+</button>
              </div>
              <div className="viewer">
                <iframe
                  key={n + "-" + zoom}
                  title="Original PDF"
                  src={base + path + "/file#page=" + n + "&zoom=" + zoom}
                />
                <div>
                  <h2>Extracted text</h2>
                  {r.page_count > 0 ? <Extract id={id} n={n} /> : <p>N/A</p>}
                </div>
              </div>
            </section>
          )}
          <section>
            <h2>Extracted metrics</h2>
            <Table
              rows={r.metrics}
              cols={{
                ...metricCols,
                Status: "status",
                Evidence: (m) => (
                  <details>
                    <summary>Source text</summary>
                    <pre>{m.source_text}</pre>
                  </details>
                ),
                ...(admin
                  ? {
                      Review: (m) => (
                        <div className="row">
                          <Action onClick={() => review(m, false)}>
                            Verify
                          </Action>
                          <Action onClick={() => review(m, true)}>
                            Correct
                          </Action>
                        </div>
                      ),
                    }
                  : {}),
              }}
            />
          </section>
          <section>
            <h2>Version history</h2>
            <View state={versions}>
              {(rows) => (
                <Table
                  rows={rows}
                  cols={{ ...reportCols, Created: "created_at" }}
                />
              )}
            </View>
          </section>
        </>
      )}
    </View>
  );
}
