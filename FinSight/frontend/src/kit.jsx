import React, { useState, useEffect } from "react";
import axios from "axios";
import { Link } from "react-router-dom";
export const base = "/api/v1";
const http = axios.create({ baseURL: base, timeout: 60000 });
export const get = async (path, params) =>
  (await http.get(path, { params })).data.data;
export const msg = (e) => e.response?.data?.error?.message || e.message;
http.interceptors.response.use(
  (r) => r,
  (e) => {
    if (e.response?.status === 401 && !e.config.url.startsWith("/auth"))
      window.dispatchEvent(new Event("expired"));
    return Promise.reject(e);
  },
);
export async function send(url, data = {}, method = "post") {
  const token = await get("/auth/csrf");
  return (
    await http.request({
      url,
      method,
      data,
      headers: { "X-CSRF-TOKEN": token },
    })
  ).data.data;
}
export function useData(path, delay = 0, revision = 0) {
  const [result, set] = useState({});
  useEffect(() => {
    let live = true,
      timer;
    set({});
    async function run() {
      try {
        const data = await get(path);
        if (live) set({ data });
      } catch (e) {
        if (live) set({ error: msg(e) });
      }
      if (delay && live) timer = setTimeout(run, delay);
    }
    if (path) run();
    return () => {
      live = false;
      clearTimeout(timer);
    };
  }, [path, delay, revision]);
  return result;
}
export function View({ state, children }) {
  return state.error ? (
    <p role="alert">{state.error}</p>
  ) : state.data == null ? (
    <p role="status">Loading…</p>
  ) : (
    children(state.data)
  );
}
export function Table({ rows, cols, empty = "No records yet." }) {
  if (!rows?.length) return <div className="empty">{empty}</div>;
  const fields =
    cols ||
    Object.fromEntries(
      Object.keys(rows[0]).map((k) => [k.replaceAll("_", " "), k]),
    );
  return (
    <div className="scroll">
      <table>
        <thead>
          <tr>
            {Object.keys(fields).map((k) => (
              <th key={k}>{k}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row, i) => (
            <tr key={i}>
              {Object.entries(fields).map(([k, v]) => (
                <td key={k}>
                  {typeof v === "function" ? v(row) : String(row[v] ?? "N/A")}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
export function Badge({ value }) {
  return (
    <span
      className={
        "badge " +
        (/ERROR|FAILED|MISSING/.test(value)
          ? "bad"
          : /INDEXED|COMPLETED|VERIFIED|ACTIVE/.test(value)
            ? "good"
            : "warn")
      }
    >
      {value?.replaceAll("_", " ")}
    </span>
  );
}
export const types = [
    "QUARTERLY_RESULT",
    "HALF_YEARLY",
    "ANNUAL_REPORT",
    "OTHER",
  ],
  qs = ["Q1", "Q2", "Q3", "Q4"];
export function Select({ items, blank, ...props }) {
  return (
    <select {...props}>
      {blank && <option value="">{blank}</option>}
      {items.map((s) => (
        <option key={s.id ?? s} value={s.id ?? s}>
          {s.name ?? s.replaceAll("_", " ")}
        </option>
      ))}
    </select>
  );
}
export function Period({ companies = [], upload = false }) {
  return (
    <>
      <Select
        name="company"
        blank={upload ? "Select company" : "All companies"}
        required={upload}
        items={
          upload
            ? companies.filter((c) => c.active)
            : companies.map((c) => c.symbol)
        }
      />
      <input
        name="fy"
        aria-label="Financial year"
        placeholder="FY2026-27"
        defaultValue={upload ? "FY2026-27" : ""}
        required={upload}
        pattern="FY20[0-9]{2}-[0-9]{2}"
      />
      <Select
        name="quarter"
        items={qs}
        blank={upload ? null : "All quarters"}
      />
      <Select
        name="type"
        items={types}
        blank={upload ? null : "All report types"}
      />
    </>
  );
}
export function Source({ row }) {
  return row.version_id ? (
    <Link
      title={row.source_text}
      to={"/report/" + row.version_id + "?page=" + row.source_page}
    >
      PDF #{row.version_id} · p. {row.source_page}
    </Link>
  ) : (
    "N/A"
  );
}
export const period = (r) =>
  [r.quarter, r.fiscal_year].filter(Boolean).join(" ") || "Unassigned";
export const reportCols = {
  Report: (r) => (
    <Link to={"/report/" + r.id}>
      {r.symbol || r.file_name} · v{r.version_no}
    </Link>
  ),
  Period: period,
  Type: (r) => r.report_type?.replaceAll("_", " ") || "N/A",
  Status: (r) => <Badge value={r.file_missing ? "FILE_MISSING" : r.status} />,
};
export const metricCols = {
  Metric: "metric_code",
  Period: period,
  Value: (r) =>
    r.value == null ? "N/A" : r.value + " " + r.currency + " " + r.unit,
  Basis: "basis",
  Source: (r) => <Source row={r} />,
};
export const fields = (e) => Object.fromEntries(new FormData(e.currentTarget));
export function Action({ children, onClick, ...props }) {
  let [busy, set] = useState(false);
  return (
    <button
      {...props}
      disabled={busy || props.disabled}
      onClick={async (e) => {
        set(true);
        try {
          await onClick(e);
        } catch (err) {
          alert(msg(err));
        } finally {
          set(false);
        }
      }}
    >
      {busy ? "Working…" : children}
    </button>
  );
}
export function Heading({ title, children }) {
  return (
    <header>
      <div>
        <div className="eyebrow">FINANCIAL REPORTS</div>
        <h1>{title}</h1>
      </div>
      {children}
    </header>
  );
}
