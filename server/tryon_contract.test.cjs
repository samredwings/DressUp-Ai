const test = require("node:test");
const assert = require("node:assert/strict");
const { normalizeCategory } = require("./tryon_contract.cjs");

test("normalizes legacy upper/lower aliases to the canonical provider contract", () => {
  assert.equal(normalizeCategory("upper"), "upper_body");
  assert.equal(normalizeCategory("lower"), "lower_body");
});

test("preserves canonical categories and defaults only omitted categories", () => {
  assert.equal(normalizeCategory("upper_body"), "upper_body");
  assert.equal(normalizeCategory("lower_body"), "lower_body");
  assert.equal(normalizeCategory("dresses"), "dresses");
  assert.equal(normalizeCategory(undefined), "upper_body");
});

test("rejects unsupported and non-string categories", () => {
  assert.equal(normalizeCategory("swimwear"), null);
  assert.equal(normalizeCategory(" UPPER "), null);
  assert.equal(normalizeCategory({}), null);
});
