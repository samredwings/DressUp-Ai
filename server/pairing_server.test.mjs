import test from "node:test";
import assert from "node:assert/strict";
import { createPairingHandler } from "./pairing_server_core.mjs";

const TOKEN = "a".repeat(64);
const ENDPOINT = "https://dressup-demo.ngrok-free.app";

function makeRequest(path, { method = "GET", token = null, body = undefined, headers = {} } = {}) {
  const requestHeaders = new Headers(headers);
  if (token) requestHeaders.set("authorization", `Bearer ${token}`);
  if (body !== undefined) requestHeaders.set("content-type", "application/json");
  return new Request(`https://pairing.example${path}`, {
    method,
    headers: requestHeaders,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

async function body(response) {
  return await response.json();
}

test("health endpoint is public and disables caching", async () => {
  const handler = createPairingHandler();
  const response = await handler(makeRequest("/health"));
  assert.equal(response.status, 200);
  assert.equal((await body(response)).status, "ok");
  assert.match(response.headers.get("cache-control"), /no-store/);
});

test("registration rejects an invalid token and an untrusted tunnel", async () => {
  const handler = createPairingHandler();
  const invalidToken = await handler(makeRequest("/register", {
    method: "POST", body: { code: "short", endpoint_url: ENDPOINT },
  }));
  assert.equal(invalidToken.status, 400);

  const invalidTunnel = await handler(makeRequest("/register", {
    method: "POST", body: { code: TOKEN, endpoint_url: "https://evil.example" },
  }));
  assert.equal(invalidTunnel.status, 400);
});

test("status requires a bearer token", async () => {
  const handler = createPairingHandler();
  const response = await handler(makeRequest("/status"));
  assert.equal(response.status, 401);
});

test("registration is returned repeatedly until the app acknowledges it", async () => {
  const handler = createPairingHandler();
  const register = await handler(makeRequest("/register", {
    method: "POST",
    body: { code: TOKEN, endpoint_url: ENDPOINT, gpu: "T4" },
  }));
  assert.equal(register.status, 200);

  for (let attempt = 0; attempt < 3; attempt += 1) {
    const status = await handler(makeRequest("/status", { token: TOKEN }));
    assert.equal(status.status, 200);
    const result = await body(status);
    assert.equal(result.status, "ready");
    assert.equal(result.endpoint_url, ENDPOINT);
    assert.equal(result.gpu, "T4");
  }

  const acknowledgement = await handler(makeRequest("/ack", { method: "POST", token: TOKEN }));
  assert.deepEqual(await body(acknowledgement), { status: "ok", acknowledged: true });
  const afterAck = await handler(makeRequest("/status", { token: TOKEN }));
  assert.deepEqual(await body(afterAck), { status: "waiting" });
});

test("acknowledgement is idempotent when a previous acknowledgement succeeded", async () => {
  const handler = createPairingHandler();
  const first = await handler(makeRequest("/ack", { method: "POST", token: TOKEN }));
  const second = await handler(makeRequest("/ack", { method: "POST", token: TOKEN }));
  assert.equal((await body(first)).acknowledged, false);
  assert.equal((await body(second)).acknowledged, false);
});

test("expired registrations return an explicit expired state", async () => {
  let currentTime = 1000;
  const handler = createPairingHandler({ now: () => currentTime, ttlMs: 100 });
  await handler(makeRequest("/register", {
    method: "POST", body: { code: TOKEN, endpoint_url: ENDPOINT },
  }));
  currentTime += 101;
  const response = await handler(makeRequest("/status", { token: TOKEN }));
  assert.equal((await body(response)).status, "expired");
});

test("oversized registrations are rejected", async () => {
  const handler = createPairingHandler();
  const response = await handler(new Request("https://pairing.example/register", {
    method: "POST",
    headers: { "content-type": "application/json", "content-length": "9000" },
    body: "{}",
  }));
  assert.equal(response.status, 413);
});
