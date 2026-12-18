import React, { useState } from "react";
import {
  BarChart,
  Bar,
  LineChart,
  Line,
  Tooltip,
  ResponsiveContainer,
  XAxis,
  YAxis,
  CartesianGrid,
  Legend,
} from "recharts";
import {
  get,
  send,
  msg,
  fields,
  Table,
  Heading,
  Select,
  View,
  useData,
  qs,
  reportCols,
  metricCols,
  Action,
  period,
  Source,
} from "./kit";
import { filterCompanies } from "./filter";
const colors = ["#157b70", "#3959ab", "#d5842b", "#9741b7", "#aa304f"];
function Chart({ data, keys, bar = false }) {
  const Frame = bar ? BarChart : LineChart,
    Series = bar ? Bar : Line;
  return data.length ? (
    <div className="chart">
      <ResponsiveContainer width="100%" height={280}>
        <Frame
          data={data}
          margin={{ top: 15, right: 28, left: 12, bottom: 12 }}
        >
          <CartesianGrid vertical={false} stroke="#e4eaf2" />
          <XAxis dataKey="label" fontSize={11} />
          <YAxis width={90} fontSize={11} />
          <Tooltip />
          <Legend />
          {keys.map((k, i) => (
            <Series
              key={k}
              dataKey={k}
              stroke={colors[i % 5]}
              fill={colors[i % 5]}
              strokeWidth={2}
              isAnimationActive={false}
            />
          ))}
        </Frame>
      </ResponsiveContainer>
    </div>
  ) : (
    <p>No compatible values to chart.</p>
  );
}
function MetricPicker({ items, ...props }) {
  return (
    <Select
      items={items.map((m) => ({ id: m.code, name: m.display_name }))}
      name="metric"
      {...props}
    />
  );
}
function Trend({ items }) {
  const [metric, set] = useState("REVENUE"),
    [basis, choose] = useState("CONSOLIDATED");
  return (
    <View state={items}>
      {(rows) => (
        <>
          <div className="row">
            <Select
              value={metric}
              onChange={(e) => set(e.target.value)}
              items={[
                ...new Set(["REVENUE", ...rows.map((r) => r.metric_code)]),
              ]}
            />
            <Select
              items={["CONSOLIDATED", "STANDALONE"]}
              value={basis}
              onChange={(e) => choose(e.target.value)}
            />
          </div>
          <TrendData
            rows={rows.filter(
              (r) => r.metric_code === metric && r.basis === basis,
            )}
          />
        </>
      )}
    </View>
  );
}
function TrendData({ rows }) {
  const factors = { CRORE: 1e7, MILLION: 1e6, LAKH: 1e5, RUPEE: 1 };
  const data = rows
    .filter(
      (r) =>
        r.currency === "INR" &&
        factors[r.unit] &&
        rows.filter((x) => period(x) === period(r)).length === 1,
    )
    .map((r) => ({ label: period(r), INR: r.value * factors[r.unit] }));
  return (
    <>
      <Chart data={data} keys={["INR"]} />
      <Table rows={rows} cols={metricCols} />
    </>
  );
}
function Profile({ id }) {
  const reports = useData("/companies/" + id + "/reports"),
    metrics = useData("/companies/" + id + "/metrics");
  return (
    <>
      <h2>Company reports</h2>
      <View state={reports}>
        {(rows) => <Table rows={rows} cols={reportCols} />}
      </View>
      <h2>Metric trend</h2>
      <Trend items={metrics} />
    </>
  );
}
export function Companies({ companies, admin, refresh }) {
  const [q, set] = useState(""),
    [sector, filter] = useState(""),
    [profile, select] = useState(),
    [edit, change] = useState();
  async function save(e) {
    e.preventDefault();
    try {
      await send(
        "/companies" + (edit.id ? "/" + edit.id : ""),
        fields(e),
        edit.id ? "put" : "post",
      );
      change(null);
      refresh();
    } catch (err) {
      alert(msg(err));
    }
  }
  return (
    <>
      <Heading title="Companies">
        {admin && (
          <button className="primary" onClick={() => change({})}>
            Add company
          </button>
        )}
      </Heading>
      {edit && (
        <section>
          <form key={edit.id} className="row" onSubmit={save}>
            {["name", "symbol", "industry", "aliases"].map((k) => (
              <input
                key={k}
                placeholder={k === "aliases" ? "Aliases, comma separated" : k}
                name={k}
                defaultValue={edit[k]}
                required={k !== "aliases"}
              />
            ))}
            <button>Save</button>
            <button type="button" onClick={() => change(null)}>
              Cancel
            </button>
          </form>
        </section>
      )}
      <section>
        <div className="row">
          <input
            className="wide"
            placeholder="Find a company or symbol"
            value={q}
            onChange={(e) => set(e.target.value)}
          />
          <Select
            blank="All industries"
            items={[...new Set(companies.map((c) => c.industry))]}
            onChange={(e) => filter(e.target.value)}
          />
        </div>
        <Table
          rows={filterCompanies(companies, q, sector)}
          cols={{
            Company: (r) => (
              <button className="link" onClick={() => select(r)}>
                {r.name}
              </button>
            ),
            Symbol: "symbol",
            Industry: "industry",
            Status: (r) => (r.active ? "Active" : "Inactive"),
            ...(admin
              ? {
                  Actions: (r) => (
                    <div className="row">
                      <Action
                        onClick={async () =>
                          change(await get("/companies/" + r.id))
                        }
                      >
                        Edit
                      </Action>
                      <Action
                        onClick={async () => {
                          await send(
                            "/companies/" + r.id + "/active",
                            { active: !r.active },
                            "patch",
                          );
                          refresh();
                        }}
                      >
                        {r.active ? "Deactivate" : "Activate"}
                      </Action>
                    </div>
                  ),
                }
              : {}),
          }}
        />
      </section>
      {profile && (
        <section>
          <h2>{profile.name}</h2>
          <Profile id={profile.id} />
        </section>
      )}
    </>
  );
}
function ratio(key) {
  return (r) => (
    <div title={r[key + "Reason"]}>
      {r[key] ?? "N/A"}{" "}
      {r[key + "Sources"]?.map((s) => (
        <div key={s.id}>
          <Source row={s} />
        </div>
      ))}
    </div>
  );
}
export function Compare({ companies }) {
  const metrics = useData("/analytics/metrics"),
    [result, set] = useState(),
    [error, fail] = useState(""),
    [busy, wait] = useState(false);
  async function submit(e) {
    e.preventDefault();
    let data = fields(e);
    data.companies = new FormData(e.currentTarget)
      .getAll("companies")
      .map(Number);
    if (data.companies.length < 2) {
      fail("Choose at least two companies.");
      return;
    }
    fail("");
    wait(true);
    set(null);
    try {
      const rows = await send("/analytics/compare", data);
      let trend = [],
        symbols = rows.map((r) => r.symbol);
      let fy = +data.fy.slice(2, 6),
        q = +data.quarter[1];
      for (let i = 0; i < 4; i++) {
        let label = "Q" + q + " FY" + fy + "-" + String(fy + 1).slice(-2);
        let values =
          i === 0
            ? rows
            : await send("/analytics/compare", {
                ...data,
                fy: label.split(" ")[1],
                quarter: "Q" + q,
              });
        trend.unshift({
          label,
          values,
          ...Object.fromEntries(values.map((r) => [r.symbol, r.normalized])),
        });
        if (--q === 0) {
          q = 4;
          fy--;
        }
      }
      set({ rows, trend, symbols, data });
    } catch (err) {
      fail(msg(err));
    } finally {
      wait(false);
    }
  }
  return (
    <>
      <Heading title="Compare companies" />
      <section>
        <View state={metrics}>
          {(items) => (
            <form onSubmit={submit}>
              <div className="row">
                {companies
                  .filter((c) => c.active)
                  .map((c) => (
                    <label key={c.id}>
                      <input type="checkbox" name="companies" value={c.id} />
                      {c.symbol}
                    </label>
                  ))}
              </div>
              <div className="row">
                <MetricPicker items={items} defaultValue="REVENUE" />
                <input
                  name="fy"
                  defaultValue="FY2026-27"
                  pattern="FY20[0-9]{2}-[0-9]{2}"
                  required
                />
                <Select name="quarter" items={qs} defaultValue="Q2" />
                <Select name="basis" items={["CONSOLIDATED", "STANDALONE"]} />
                <button className="primary" disabled={busy}>
                  {busy ? "Comparing…" : "Compare"}
                </button>
              </div>
            </form>
          )}
        </View>
        {error && <p role="alert">{error}</p>}
      </section>
      {result && (
        <>
          <section>
            <h2>
              {result.data.metric} · {result.data.quarter} {result.data.fy}
            </h2>
            {result.rows
              .filter((r) => r.warning)
              .map((r) => (
                <p key={r.symbol}>
                  {r.symbol} — {r.warning}
                </p>
              ))}
            <Table
              rows={result.rows}
              cols={{
                Company: "symbol",
                ...metricCols,
                "YoY %": ratio("yoy"),
                "QoQ %": ratio("qoq"),
                "Net margin %": ratio("netMargin"),
                "Operating margin %": ratio("operatingMargin"),
              }}
            />
            <p>
              N/A indicates missing or ambiguous inputs, incompatible units or a
              zero denominator.
            </p>
            <Chart
              bar
              data={result.rows
                .filter((r) => r.normalized != null)
                .map((r) => ({ label: r.symbol, INR: r.normalized }))}
              keys={["INR"]}
            />
          </section>
          <section>
            <h2>Four-quarter trend · INR</h2>
            <Chart data={result.trend} keys={result.symbols} />
            <details>
              <summary>Trend sources</summary>
              <Table
                rows={result.trend.flatMap((r) =>
                  r.values.filter((v) => v.version_id),
                )}
                cols={{ Company: "symbol", ...metricCols }}
              />
            </details>
          </section>
        </>
      )}
    </>
  );
}
