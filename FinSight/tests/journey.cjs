// Run only with a dedicated test database and storage. Uses temporary TEST fixtures.
const { chromium } = require("playwright-core"),
  { PDFDocument } = require("pdf-lib"),
  fs = require("fs"),
  path = require("path"),
  assert = require("node:assert/strict");
const base = "http://127.0.0.1:18090",
  api = base + "/api/v1";
async function pdf(amount, word) {
  let doc = await PDFDocument.create();
  doc
    .addPage()
    .drawText("TEST financial report for automated checks", {
      x: 40,
      y: 700,
      size: 14,
    });
  doc
    .addPage()
    .drawText(
      "TEST Consolidated Financial Results\nRs. in crore\nQuarter ended 30.09.2026 | Quarter ended 30.06.2026\nRevenue " +
        amount +
        " 100\nNet profit 24 20\nOperating profit 30 24\nOperating cash flow " +
        word,
      { x: 40, y: 700, size: 12, lineHeight: 20 },
    );
  return Buffer.from(await doc.save());
}
if (process.argv.includes("--fixtures")) {
  Promise.all([[120,"original"],[130,"revised"],[180,"comparison"]].map(async ([amount,word])=>{
    const file=path.join(__dirname,"TEST-"+word+".pdf");
    if(!fs.existsSync(file))fs.writeFileSync(file,await pdf(amount,word),{flag:"wx"});
  })).catch(e=>{console.error(e);process.exitCode=1});
  return;
}
async function run() {
  assert.match(process.env.DB_URL || "", /\/finsight_test$/);
  assert.ok(process.env.STORAGE_ROOT);
  const browser = await chromium.launch({ channel: "chrome", headless: true });
  try {
    const page = await browser.newPage();
    page.setDefaultTimeout(12000);
    page.on("pageerror", (e) => console.log("JS error", e.message));
    const ui = (text) => page.getByText(text, { exact: true }).first();
    const input = (name) => page.locator('[name="' + name + '"]');
    const req = page.request;
    async function get(route) {
      let r = await req.get(api + route);
      assert.equal(r.status(), 200, route + " " + r.status());
      return (await r.json()).data;
    }
    async function post(route, data = {}, method = "POST") {
      let r = await req.fetch(api + route, {
        method,
        data,
        headers: { "X-CSRF-TOKEN": await get("/auth/csrf") },
      });
      assert.ok(r.ok(), route + " " + r.status());
      return (await r.json()).data;
    }
    async function until(fn) {
      for (let i = 0; i < 70; i++) {
        let v = await fn();
        if (v) return v;
        await page.waitForTimeout(500);
      }
      throw Error("Timed out waiting for " + fn);
    }
    await page.goto(base);
    await input("username").fill("admin");
    await input("password").fill(process.env.ADMIN_BOOTSTRAP_PASSWORD);
    await page.getByRole("button", { name: "Sign in" }).click();
    await ui("Overview").waitFor();
    const companies = (await get("/companies")).filter(
      (c) => c.industry !== "Banking",
    );
    const c = companies[0];
    console.log("Login and dashboard OK");
    if (process.argv.includes("--restart")) {
      await until(async () => (await get("/search?q=revised")).total === 1);
      assert.equal((await get("/search?q=revised")).total, 1);
      console.log("Restart reload OK");
      return;
    }
    await ui("Ingestion Center").click();
    const first = await pdf(120, "uniqueoriginal");
    await input("file").setInputFiles({
      name: "TEST.pdf",
      mimeType: "application/pdf",
      buffer: first,
    });
    await page.locator("form select[name=company]").selectOption(String(c.id));
    await input("quarter").selectOption("Q2");
    await ui("Upload PDF").click();
    await until(async () =>
      (await get("/reports")).find(
        (r) => r.status === "INDEXED" || r.status === "NEEDS_REVIEW",
      ),
    );
    let v = (await get("/reports")).find((r) => r.symbol === c.symbol);
    assert.equal(v.status, "INDEXED", v.reason);
    let detail = await get("/reports/" + v.id);
    assert.equal(detail.metrics.length, 6);
    assert.equal(detail.metrics[0].source_page, 2);
    console.log("Upload, validation, metric trace OK");
    await ui("Search").click();
    await input("q").fill('"cash flow" AND operating');
    await page.getByRole("button", { name: "Search", exact: true }).click();
    await ui("Open PDF at page 2").click();
    await page.locator("iframe").waitFor();
    assert.match(await page.locator("iframe").getAttribute("src"), /#page=2/);
    assert.equal(
      (
        await req.get(api + "/reports/" + v.id + "/file", {
          headers: { Range: "bytes=0-9" },
        })
      ).status(),
      206,
    );
    console.log("Search, viewer and HTTP Range OK");
    const compare = {
      companies: companies.slice(0, 2).map((c) => c.id),
      metric: "REVENUE",
      fy: "FY2026-27",
      quarter: "Q2",
      basis: "CONSOLIDATED",
    };
    let values = await post("/analytics/compare", compare);
    assert.equal(values[0].qoq, 20);
    assert.equal(values[0].netMargin, 20);
    assert.ok(values[1].warning);
    await ui("Compare").click();
    for (let id of compare.companies)
      await page.locator('input[value="' + id + '"]').check();
    await page.getByRole("button", { name: "Compare", exact: true }).click();
    await ui("Four-quarter trend · INR").waitFor();
    assert.equal(
      (
        await get(
          "/search?q=" +
            encodeURIComponent("Show " + c.symbol + " revenue in Q2 FY27"),
        )
      ).answers[0].value,
      120,
    );
    console.log("Compare, charts and structured queries OK");
    const file = path.join(
      process.env.STORAGE_ROOT,
      "inbox",
      c.symbol + "_Q2_FY2026-27.pdf",
    );
    fs.writeFileSync(file, first);
    await Promise.all([post("/ingestion/scan"), post("/ingestion/scan")]);
    await until(async () =>
      (await get("/ingestion/jobs")).some((j) => j.skipped_duplicate),
    );
    await until(async () =>
      (await get("/ingestion/jobs")).every(
        (j) => !["RUNNING", "QUEUED"].includes(j.status),
      ),
    );
    assert.equal((await get("/reports")).length, 1);
    fs.writeFileSync(file, await pdf(130, "revised"));
    await until(async () => (await get("/search?q=revised")).total === 1);
    assert.equal((await get("/search?q=uniqueoriginal")).total, 0);
    assert.equal(
      (await get("/search?q=uniqueoriginal&includeOld=true")).total,
      1,
    );
    let versions = await get("/reports/" + v.id + "/versions");
    assert.equal(versions.length, 2);
    assert.equal(versions[1].status, "SUPERSEDED");
    console.log("Watcher, duplicate race and superseding OK");
    let job = await post("/reports/" + versions[0].id + "/reindex");
    await until(
      async () => (await get("/ingestion/jobs/" + job)).status === "COMPLETED",
    );
    assert.equal((await get("/search?q=revised")).total, 1);
    let metric = (await get("/reports/" + versions[0].id)).metrics[0];
    await post("/admin/metrics/" + metric.id, { value: 140 }, "PATCH");
    assert.equal((await post("/analytics/compare", compare))[0].value, 140);
    console.log("Reindex and audited correction OK");
    const unknown = path.join(
      process.env.STORAGE_ROOT,
      "inbox",
      "TEST-unknown.pdf",
    );
    fs.writeFileSync(unknown, await pdf(180, "ambiguous"));
    const unassigned = await until(async () =>
      (await get("/reports")).find(
        (r) => !r.company_id && r.status === "NEEDS_REVIEW",
      ),
    );
    const assigned = await post(
      "/reports/" + unassigned.id + "/assign",
      {
        company: companies[1].id,
        fy: "FY2026-27",
        quarter: "Q2",
        type: "QUARTERLY_RESULT",
      },
      "PATCH",
    );
    await until(
      async () =>
        (await get("/ingestion/jobs/" + assigned)).status === "COMPLETED",
    );
    assert.equal((await get("/reports/" + unassigned.id)).status, "SUPERSEDED");
    assert.equal((await post("/analytics/compare", compare))[1].value, 180);
    console.log("Review assignment and two-company comparison OK");
    const test = await post("/companies", {
      symbol: "TESTONLY",
      name: "TEST Only",
      industry: "TEST",
    });
    await post(
      "/companies/" + test.id,
      { symbol: "TESTONLY", name: "TEST Revised", industry: "TEST" },
      "PUT",
    );
    await post("/companies/" + test.id + "/active", { active: false }, "PATCH");
    assert.equal((await get("/companies/" + test.id)).name, "TEST Revised");
    assert.equal(!!(await get("/companies/" + test.id)).active, false);
    console.log("Company administration OK");
    let password = require("crypto").randomUUID();
    await post("/admin/users", {
      username: "testreader",
      password,
      role: "USER",
    });
    await post("/auth/logout");
    await post("/auth/login", { username: "testreader", password });
    assert.equal((await req.get(api + "/admin/users")).status(), 403);
    assert.equal((await req.get(api + "/reports")).status(), 200);
    console.log("Role restrictions OK");
  } catch (e) {
    console.log(
      "Failure",
      e.message,
      (await page.locator("body").innerText({ timeout: 2000 })).slice(0, 900),
    );
    throw e;
  } finally {
    await Promise.race([
      browser.close(),
      new Promise((r) => setTimeout(r, 3000)),
    ]);
  }
}
run()
  .then(() => process.exit(0))
  .catch((e) => {
    console.error(e.message, e.stack?.split("\n").slice(-4));
    process.exit(1);
  });
