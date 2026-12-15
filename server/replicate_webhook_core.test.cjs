const test = require("node:test");
const assert = require("node:assert/strict");
const { dispatchReplicateWebhook } = require("./replicate_webhook_core.cjs");

function state() {
  const job = { id: "job-1", status: "processing", predictionId: "prediction-1" };
  return {
    jobQueue: new Map([[job.id, job]]),
    predictionJobs: new Map([["prediction-1", job.id]]),
    seenWebhooks: new Map(),
  };
}

test("completes a matching job and remembers the event only after dispatch", () => {
  const store = state();
  const result = dispatchReplicateWebhook({
    rawBody: Buffer.from(JSON.stringify({ id: "prediction-1", status: "succeeded", output: ["image"] })),
    webhookId: "event-1", now: 1234, ...store,
  });
  assert.equal(result.status, 200);
  assert.equal(store.jobQueue.get("job-1").status, "completed");
  assert.deepEqual(store.jobQueue.get("job-1").result, { images: ["image"] });
  assert.equal(store.jobQueue.get("job-1").completedAt, 1234);
  assert.equal(store.seenWebhooks.get("event-1"), 1234);
});

test("does not consume a webhook ID when JSON is malformed", () => {
  const store = state();
  const result = dispatchReplicateWebhook({ rawBody: Buffer.from("{"), webhookId: "event-2", now: 1234, ...store });
  assert.equal(result.status, 400);
  assert.equal(store.seenWebhooks.has("event-2"), false);
});

test("returns a retryable non-success status for an unknown prediction ID", () => {
  const store = state();
  const result = dispatchReplicateWebhook({
    rawBody: Buffer.from(JSON.stringify({ id: "unknown", status: "succeeded", output: [] })),
    webhookId: "event-3", now: 1234, ...store,
  });
  assert.equal(result.status, 404);
  assert.equal(store.seenWebhooks.has("event-3"), false);
});

test("acknowledges duplicate events without dispatching twice", () => {
  const store = state();
  store.seenWebhooks.set("event-4", 1000);
  const result = dispatchReplicateWebhook({
    rawBody: Buffer.from(JSON.stringify({ id: "prediction-1", status: "succeeded", output: ["new"] })),
    webhookId: "event-4", now: 1234, ...store,
  });
  assert.equal(result.status, 200);
  assert.equal(result.duplicate, true);
  assert.equal(store.jobQueue.get("job-1").status, "processing");
});


test("acknowledges late callbacks for jobs already failed locally", () => {
  const store = state();
  store.jobQueue.get("job-1").status = "failed";
  const result = dispatchReplicateWebhook({
    rawBody: Buffer.from(JSON.stringify({ id: "prediction-1", status: "succeeded", output: ["late-image"] })),
    webhookId: "event-late", now: 1234, ...store,
  });
  assert.equal(result.status, 200);
  assert.equal(store.jobQueue.get("job-1").status, "failed");
  assert.equal(store.seenWebhooks.get("event-late"), 1234);
});
