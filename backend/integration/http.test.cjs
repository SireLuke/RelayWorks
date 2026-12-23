const {test} = require("node:test");
const assert = require("node:assert/strict");
const {setTimeout: delay} = require("node:timers/promises");
const {PrismaClient} = require("@prisma/client");
const bcrypt = require("bcryptjs");
const {randomUUID} = require("node:crypto");

test("HTTP contract: browser origin, login, task creation and tenant isolation", {timeout: 90000}, async () => {
  // Only run against the disposable CI database; never seed a production database.
  assert.equal(process.env.NODE_ENV, "test");
  const db = new URL(process.env.DATABASE_URL);
  assert.equal(db.hostname, "localhost");
  assert.equal(db.pathname, "/relayworks_http_test");
  const base = "http://127.0.0.1:" + (process.env.PORT || "43129");
  async function request(path, status, {method = "GET", token, body, origin} = {}) {
    const headers = {};
    if (token) headers.Authorization = "Bearer " + token;
    if (origin) headers.Origin = origin;
    if (body !== undefined) headers["Content-Type"] = "application/json";
    const response = await fetch(base + path, {method, headers, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(5000)});
    assert.equal(response.status, status, method + " " + path);
    return {data: await response.json(), headers: response.headers};
  }
  let ready = false;
  for (let i = 0; i < 40; i++) {
    try {
      const response = await fetch(base + "/health", {signal: AbortSignal.timeout(1000)});
      if (response.ok) { ready = true; break; }
    } catch {}
    await delay(500);
  }
  assert.ok(ready, "API and database did not become ready");
  const policy = (await request("/policy", 200)).data;
  assert.equal(policy.par.demurrageProtectionYears, 5);
  assert.equal(policy.par.demurrageNoticeGraceYears, 1);
  assert.equal(policy.par.demurrageEarliestEligibilityYear, 6);
  assert.equal(policy.par.demurrageExemptionYears, 6);
  assert.equal(policy.par.demurrageQualifyingActivityMaintainsProtection, true);
  assert.equal(policy.par.demurrageAutomaticChargeEnabled, false);
  assert.equal(policy.parIssuance.enabled, false);
  const origin = "http://localhost:5173";
  const health = await request("/health", 200, {origin});
  assert.equal(health.data.database, "connected");
  assert.equal(health.headers.get("access-control-allow-origin"), origin);
  const denied = await fetch(base + "/health", {headers: {Origin: "https://untrusted.invalid"}, signal: AbortSignal.timeout(5000)});
  assert.equal(denied.headers.get("access-control-allow-origin"), null);
  const preflight = await fetch(base + "/tasks", {method: "OPTIONS", headers: {Origin: origin, "Access-Control-Request-Method": "POST", "Access-Control-Request-Headers": "authorization,content-type"}, signal: AbortSignal.timeout(5000)});
  assert.equal(preflight.status, 204);
  assert.equal(preflight.headers.get("access-control-allow-origin"), origin);
  assert.match(preflight.headers.get("access-control-allow-headers"), /authorization/i);
  await request("/tasks", 401);
  await request("/tasks", 401, {token: "invalid"});
  const prisma = new PrismaClient();
  const suffix = randomUUID();
  const password = "fixture-password-only";
  const hash = await bcrypt.hash(password, 4);
  const tenants = [];
  try {
    for (const label of ["a", "b"]) {
      const operator = await prisma.operator.create({data: {name: "http-fixture-" + suffix + label}});
      tenants.push(operator.id);
      await prisma.owner.create({data: {operatorId: operator.id, email: label + suffix + "@example.invalid", password: hash}});
    }
    const login = async label => (await request("/auth/login", 200, {method: "POST", body: {email: label + suffix + "@example.invalid", password}, origin})).data.token;
    await request("/auth/login", 401, {method: "POST", body: {email: "a" + suffix + "@example.invalid", password: "wrong"}});
    const a = await login("a"), b = await login("b");
    assert.ok(a && b);
    const created = (await request("/tasks", 201, {method: "POST", token: a, origin, body: {title: "HTTP fixture", description: "integration only", payoutAmount: 0}})).data.task;
    assert.equal(created.operatorId, tenants[0]);
    assert.equal(created.status, "UNASSIGNED");
    assert.equal((await request("/tasks/" + created.id, 200, {token: a})).data.task.id, created.id);
    await request("/tasks/" + created.id, 404, {token: b});
    assert.ok(!(await request("/tasks", 200, {token: b})).data.tasks.some(t => t.id === created.id));
  } finally {
    try {
      await prisma.task.deleteMany({where: {operatorId: {in: tenants}}});
      await prisma.owner.deleteMany({where: {operatorId: {in: tenants}}});
      await prisma.operator.deleteMany({where: {id: {in: tenants}}});
    } finally { await prisma.$disconnect(); }
  }
});
