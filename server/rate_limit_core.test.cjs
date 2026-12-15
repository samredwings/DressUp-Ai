const test = require("node:test");
const assert = require("node:assert/strict");
const { consumeRateLimit } = require("./rate_limit_core.cjs");

test("allows requests under the fixed window and records their timestamps", () => {
  assert.deepEqual(consumeRateLimit([1000], 2000, 10_000, 3), {
    allowed: true, timestamps: [1000, 2000], retryAfterSeconds: 0,
  });
});

test("blocks at the limit and reports the time until the oldest request expires", () => {
  assert.deepEqual(consumeRateLimit([10_000, 15_000], 20_000, 15_000, 2), {
    allowed: false, timestamps: [10_000, 15_000], retryAfterSeconds: 5,
  });
});

test("drops timestamps outside the window before admitting a new request", () => {
  assert.deepEqual(consumeRateLimit([1, 2], 20_000, 10_000, 2), {
    allowed: true, timestamps: [20_000], retryAfterSeconds: 0,
  });
});
