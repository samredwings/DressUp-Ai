const test = require("node:test");
const assert = require("node:assert/strict");
const { attachRequestContext, SAFE_REQUEST_ID } = require("./request_context.cjs");

function call(value) {
  const req = { get: () => value, headers: {} };
  const headers = {};
  const res = { set: (name, data) => { headers[name] = data; } };
  let nextCalled = false;
  attachRequestContext(req, res, () => { nextCalled = true; });
  return { req, headers, nextCalled };
}

test("preserves a bounded opaque request ID and returns it in the response header", () => {
  const result = call("client-request-123");
  assert.equal(result.req.requestId, "client-request-123");
  assert.equal(result.headers["x-request-id"], "client-request-123");
  assert.equal(result.nextCalled, true);
});

test("replaces malformed, oversized and header-injection request IDs", () => {
  for (const invalid of ["", "a".repeat(81), "bad\r\nset-cookie: yes", "Bearer secret"]) {
    const result = call(invalid);
    assert.match(result.req.requestId, /^[0-9a-f-]{36}$/i);
    assert.equal(result.headers["x-request-id"], result.req.requestId);
  }
});

test("request IDs use only a non-identifying safe character set", () => {
  assert.equal(SAFE_REQUEST_ID.test("trace.123_a-b"), true);
  assert.equal(SAFE_REQUEST_ID.test("person@example.com"), false);
});
