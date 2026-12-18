import React, { useState, useEffect } from "react";
import { createRoot } from "react-dom/client";
import {
  HashRouter,
  Routes,
  Route,
  NavLink,
  Link,
  Navigate,
  useLocation,
  useNavigate,
} from "react-router-dom";
import {
  ChartNoAxesCombined,
  Search,
  Building2,
  FileText,
  LayoutDashboard,
  GitCompareArrows,
  Inbox,
  LogOut,
  Settings,
} from "lucide-react";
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
  qs,
  reportCols,
} from "./kit";
import { SearchPage, Viewer, Reports } from "./Research";
import { Companies, Compare } from "./Companies";
import { Intake, Admin } from "./Intake";
import "./app.css";
function Login({ onLogin }) {
  const [error, set] = useState("");
  async function login(e) {
    e.preventDefault();
    try {
      onLogin(await send("/auth/login", fields(e)));
    } catch (err) {
      set(msg(err));
    }
  }
  return (
    <div className="login">
      <section>
        <div className="brand">
          <ChartNoAxesCombined /> FinSight
        </div>
        <h1>Sign in</h1>
        <p>Explore your financial report library.</p>
        <form onSubmit={login}>
          <label>
            Username
            <input autoComplete="username" name="username" required />
          </label>
          <label>
            Password
            <input
              name="password"
              type="password"
              autoComplete="current-password"
              required
            />
          </label>
          {error && <p role="alert">{error}</p>}
          <button className="primary">Sign in</button>
        </form>
      </section>
    </div>
  );
}
function Dashboard({ admin }) {
  const dash = useData("/analytics/dashboard");
  const [q, setQ] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const navigate = useNavigate();

  async function triggerFetch(mode) {
    setBusy(true);
    try {
      const jobId = await send("/ingestion/fetch", { mode });
      setNotice("Started job #" + jobId + " (" + mode + ")");
      navigate("/ingest");
    } catch (e) {
      setNotice(msg(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <Heading title="Dashboard" />
      <section>
        <form
          className="row"
          onSubmit={(e) => {
            e.preventDefault();
            if (q.trim()) navigate("/search?q=" + encodeURIComponent(q.trim()));
          }}
        >
          <input
            className="wide"
            placeholder="Search financial reports (e.g. TCS revenue, Reliance net profit, EBITDA, debt)…"
            value={q}
            onChange={(e) => setQ(e.target.value)}
            required
          />
          <button className="primary">Search</button>
        </form>
        {admin && (
          <div className="row" style={{ marginTop: "0.75rem" }}>
            <button
              className="primary"
              disabled={busy}
              onClick={() => triggerFetch("FETCH_INITIAL")}
            >
              Fetch Initial Reports
            </button>
            <button
              disabled={busy}
              onClick={() => triggerFetch("FETCH_NEW_FY27")}
            >
              Fetch New Reports – FY 2026–27
            </button>
            {notice && <span role="status">{notice}</span>}
          </div>
        )}
      </section>
      <View state={dash}>
        {(d) => (
          <>
            <div className="stats">
              <section>
                <small>Active companies</small>
                <strong>{d.counts?.companies ?? 0}</strong>
              </section>
              <section>
                <small>Companies w/ reports</small>
                <strong>{d.counts?.companiesWithReports ?? 0}</strong>
              </section>
              <section>
                <small>Verified reports</small>
                <strong>{d.counts?.reports ?? 0}</strong>
              </section>
              <section>
                <small>Indexed &amp; searchable</small>
                <strong>{d.counts?.indexed ?? 0}</strong>
              </section>
            </div>
            <section>
              <h2>Recent reports</h2>
              <Table
                cols={{
                  Title: (r) => r.title || r.file_name,
                  Company: (r) => r.name || r.symbol,
                  Period: (r) => [r.quarter, r.fiscal_year].filter(Boolean).join(" ") || "N/A",
                  Status: (r) => <Badge value={r.file_missing ? "FILE_MISSING" : r.status} />,
                  PDF: (r) => <Link to={"/report/" + r.id}>Open PDF</Link>,
                }}
                rows={d.recent}
                empty={
                  admin ? (
                    <Link to="/ingest">Go to Acquisition Center →</Link>
                  ) : (
                    "Ask an administrator to add reports."
                  )
                }
              />
            </section>
            <section>
              <h2>Recent acquisition status</h2>
              <Table
                rows={d.activity}
                cols={{
                  Job: (r) => "#" + r.id + " " + r.type,
                  Status: (r) => <Badge value={r.status} />,
                  Discovered: "discovered",
                  Processed: "processed",
                  Failed: "failed",
                  Started: "started_at",
                }}
              />
            </section>
          </>
        )}
      </View>
    </>
  );
}
const links = [
  ["/", "Dashboard", LayoutDashboard, Dashboard],
  ["/search", "Search", Search, SearchPage],
  ["/reports", "Reports", FileText, Reports],
  ["/companies", "Companies", Building2, Companies],
  ["/ingest", "Acquisition", Inbox, Intake],
  ["/admin", "Admin", Settings, Admin],
];
function Home({ user, onLogin }) {
  const admin = user.role === "ADMIN",
    [rev, set] = useState(0),
    state = useData("/companies", 0, rev);
  const routes = admin ? links : links.slice(0, 4),
    loc = useLocation();
  return (
    <div className="shell">
      <aside>
        <div className="brand">
          <ChartNoAxesCombined /> FinSight
        </div>
        <nav>
          {routes.map(([path, label, Icon]) => (
            <NavLink key={path} to={path}>
              <Icon size={18} />
              {label}
            </NavLink>
          ))}
        </nav>
        <footer>
          <small>
            {user.username} · {user.role}
          </small>
          <button
            onClick={async () => {
              try {
                await send("/auth/logout");
                onLogin(null);
              } catch (e) {
                alert(msg(e));
              }
            }}
          >
            <LogOut size={16} /> Sign out
          </button>
        </footer>
      </aside>
      <main>
        <View state={state}>
          {(companies) => (
            <Routes location={loc} key={loc.pathname}>
              {[...routes, ["/report/:id", "Viewer", FileText, Viewer]].map(
                ([p, , , Component]) => (
                  <Route
                    key={p}
                    path={p}
                    element={
                      <Component
                        companies={companies}
                        admin={admin}
                        refresh={() => set(rev + 1)}
                      />
                    }
                  />
                ),
              )}
              <Route path="*" element={<Navigate to="/" />} />
            </Routes>
          )}
        </View>
      </main>
    </div>
  );
}
function App() {
  let [user, set] = useState(),
    [error, fail] = useState("");
  useEffect(() => {
    window.addEventListener("expired", () => set(null));
    get("/auth/me")
      .then(set)
      .catch((e) => {
        if (e.response?.status === 401) set(null);
        else fail(msg(e));
      });
  }, []);
  return error ? (
    <p role="alert">{error}</p>
  ) : user === undefined ? (
    <p>Connecting…</p>
  ) : user ? (
    <Home user={user} onLogin={set} />
  ) : (
    <Login onLogin={set} />
  );
}
createRoot(document.getElementById("root")).render(
  <HashRouter>
    <App />
  </HashRouter>,
);
