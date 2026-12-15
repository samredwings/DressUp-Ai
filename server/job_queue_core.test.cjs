const test = require("node:test");
const assert = require("node:assert/strict");
const { reclaimStuckJobs } = require("./job_queue_core.cjs");

test("reclaims a provider job that exceeds its processing deadline", () => {
  const jobs = new Map([["stuck", { id: "stuck", status: "processing", backend: "replicate", createdAt: 1000 }]]);
  const reclaimed = reclaimStuckJobs(jobs, 16_000, 10_000);
  assert.equal(reclaimed.length, 1);
  assert.equal(reclaimed[0].id, "stuck");
  assert.equal(jobs.get("stuck").status, "failed");
  assert.equal(jobs.get("stuck").completedAt, 16_000);
});

test("does not reclaim recent, completed, or failed jobs", () => {
  const jobs = new Map([
    ["recent", { status: "processing", createdAt: 9_000 }],
    ["done", { status: "completed", createdAt: 1 }],
    ["failed", { status: "failed", createdAt: 1 }],
  ]);
  assert.deepEqual(reclaimStuckJobs(jobs, 10_000, 5_000), []);
  assert.equal(jobs.get("recent").status, "processing");
});

test("records a timestamp for reclaimed jobs missing a valid creation time", () => {
  const jobs = new Map([["bad-clock", { status: "processing", createdAt: "invalid" }]]);
  assert.deepEqual(reclaimStuckJobs(jobs, 20_000, 10_000), []);
});
