import React, { useState } from "react";
import { Link } from "react-router-dom";
import {
  send,
  msg,
  fields,
  Table,
  Badge,
  Heading,
  Select,
  View,
  useData,
  Action,
  Period,
} from "./kit";
const stages = [
  "Discovery",
  "Stability",
  "Validation",
  "Hash",
  "Storage",
  "Text",
  "Metrics",
  "Index",
  "Commit",
  "Published",
];
function Items({ id }) {
  let items = useData("/ingestion/jobs/" + id + "/items", 2000);
  let companyRows = useData("/ingestion/jobs/" + id + "/companies", 2000);
  return (
    <>
      <section>
        <h2>Job #{id} · company-wise status</h2>
        <View state={companyRows}>
          {(rows) => (
            <Table
              rows={rows}
              empty="No per-company breakdown for this job type."
              cols={{
                Company: (r) => (
                  <>
                    <b>{r.company_name}</b> <small>({r.symbol})</small>
                  </>
                ),
                Discovered: "discovered",
                Downloaded: "downloaded",
                Processed: "processed",
                Duplicates: "duplicates",
                Failed: "failed",
                Status: (r) => <Badge value={r.status} />,
                Details: (r) => r.error_message || "—",
                Reports: (r) => (
                  <Link to={"/reports?company=" + r.symbol}>View reports</Link>
                ),
              }}
            />
          )}
        </View>
      </section>
      <section>
        <h2>Job #{id} · files</h2>
        <View state={items}>
          {(rows) => (
            <Table
              rows={rows}
              cols={{
                File: (r) =>
                  r.version_id ? (
                    <Link to={"/report/" + r.version_id}>{r.filename}</Link>
                  ) : (
                    r.filename
                  ),
                Stage: (r) => (
                  <>
                    <progress value={r.stage} max="10" /> {r.stage}/10{" "}
                    {stages[r.stage - 1] || ""}
                  </>
                ),
                Status: (r) => <Badge value={r.status} />,
                Details: (r) => r.message || r.reason || "—",
                Updated: "updated_at",
              }}
            />
          )}
        </View>
      </section>
    </>
  );
}
export function Intake({ companies }) {
  let [id, set] = useState(),
    [notice, show] = useState(""),
    [company, choose] = useState(""),
    [busy, wait] = useState(false);
  const jobs = useData("/ingestion/jobs", 2000);
  async function start(path, body) {
    wait(true);
    try {
      let n = await send("/ingestion/" + path, body);
      set(n);
      show("Job #" + n + " submitted");
    } catch (e) {
      show(msg(e));
    } finally {
      wait(false);
    }
  }
  return (
    <>
      <Heading title="Acquisition Center" />
      <section>
        <h2>Fetch financial reports</h2>
        <div className="row">
          <button
            className="primary"
            disabled={busy}
            onClick={() => start("fetch", { mode: "FETCH_INITIAL" })}
          >
            Fetch Initial Reports
          </button>
          <button
            className="primary"
            disabled={busy}
            onClick={() => start("fetch", { mode: "FETCH_NEW_FY27" })}
          >
            Fetch New Reports – FY 2026–27
          </button>
          <button
            disabled={busy}
            onClick={() => start("fetch", { mode: "RETRY_FAILED_COMPANIES" })}
          >
            Retry Failed
          </button>
        </div>
        <div className="row" style={{ marginTop: "0.75rem" }}>
          <Select
            items={companies.filter((c) => c.active)}
            blank="Select company"
            value={company}
            onChange={(e) => choose(e.target.value)}
          />
          <button
            disabled={busy || !company}
            onClick={() =>
              start("fetch", {
                mode: "FETCH_COMPANY",
                companyId: Number(company),
              })
            }
          >
            Fetch Selected Company
          </button>
        </div>
        <h2>Upload PDF</h2>
        <form
          className="row"
          onSubmit={(e) => {
            e.preventDefault();
            start("upload", new FormData(e.currentTarget));
          }}
        >
          <input type="file" accept=".pdf" name="file" required />
          <Period companies={companies} upload />
          <button className="primary" disabled={busy}>
            Upload PDF
          </button>
        </form>
        <p role="status">{notice}</p>
      </section>
      {id && <Items id={id} />}
      <section>
        <h2>Ingestion jobs</h2>
        <View state={jobs}>
          {(rows) => (
            <Table
              rows={rows}
              cols={{
                Job: (r) => (
                  <button onClick={() => set(r.id)}>
                    #{r.id} {r.type}
                  </button>
                ),
                Status: (r) => <Badge value={r.status} />,
                Started: "started_at",
                Files: "discovered",
                Processed: "processed",
                Duplicates: "skipped_duplicate",
                Failed: "failed",
                Action: (r) =>
                  ["QUEUED", "RUNNING"].includes(r.status) ? (
                    <button onClick={() => start("jobs/" + r.id + "/cancel")}>
                      Cancel
                    </button>
                  ) : r.failed || r.status === "INTERRUPTED" ? (
                    <button onClick={() => start("jobs/" + r.id + "/retry")}>
                      Retry
                    </button>
                  ) : (
                    "—"
                  ),
              }}
            />
          )}
        </View>
      </section>
    </>
  );
}
function Records({ path, rev }) {
  let state = useData("/admin/" + path, 0, rev);
  return <View state={state}>{(rows) => <Table rows={rows} />}</View>;
}
export function Admin() {
  let [rev, set] = useState(0),
    [error, fail] = useState("");
  async function save(e, path) {
    e.preventDefault();
    const form = e.currentTarget;
    try {
      await send(
        "/admin/" + path,
        fields(e),
        path === "settings" ? "put" : "post",
      );
      form.reset();
      fail("");
      set(rev + 1);
    } catch (err) {
      fail(msg(err));
    }
  }
  return (
    <>
      <Heading title="Administration">
        <button onClick={() => set(rev + 1)}>Refresh</button>
      </Heading>
      {error && <p role="alert">{error}</p>}
      <section>
        <h2>Users</h2>
        <form className="row" onSubmit={(e) => save(e, "users")}>
          <input name="username" placeholder="Username" required />
          <input
            type="password"
            name="password"
            placeholder="Password · 12+ characters"
            minLength={12}
            required
          />
          <Select name="role" items={["USER", "ADMIN"]} />
          <button>Add user</button>
        </form>
        <Records path="users" rev={rev} />
      </section>
      <section>
        <h2>File stability</h2>
        <form className="row" onSubmit={(e) => save(e, "settings")}>
          <input
            type="number"
            min={1}
            max={60}
            name="stability_seconds"
            required
          />
          seconds<button>Save</button>
        </form>
        <Records path="settings" rev={rev} />
      </section>
      {["ingestion-logs", "audit-log"].map((path) => (
        <section key={path}>
          <h2>{path.replace("-", " ")}</h2>
          <Records path={path} rev={rev} />
        </section>
      ))}
    </>
  );
}
