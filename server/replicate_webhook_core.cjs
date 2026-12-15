function dispatchReplicateWebhook({ rawBody, webhookId, jobQueue, predictionJobs, seenWebhooks, now = Date.now() }) {
  if (!Buffer.isBuffer(rawBody)) return { status: 400, error: "Invalid webhook body" };
  if (typeof webhookId !== "string" || !webhookId || !(jobQueue instanceof Map) ||
      !(predictionJobs instanceof Map) || !(seenWebhooks instanceof Map)) {
    return { status: 400, error: "Invalid webhook context" };
  }

  let data;
  try {
    data = JSON.parse(rawBody.toString("utf8"));
  } catch {
    return { status: 400, error: "Invalid webhook payload" };
  }
  if (!data || typeof data !== "object" || Array.isArray(data) ||
      typeof data.id !== "string" || !data.id ||
      !["succeeded", "failed"].includes(data.status)) {
    return { status: 400, error: "Invalid webhook payload" };
  }

  if (seenWebhooks.has(webhookId)) return { status: 200, duplicate: true };

  const jobId = predictionJobs.get(data.id);
  const job = jobId ? jobQueue.get(jobId) : null;
  if (!job) return { status: 404, error: "Prediction job not found" };
  if (job.status !== "processing") {
    // A late provider callback must not revive a job already timed out locally.
    // Acknowledge it once so the provider does not retry forever.
    seenWebhooks.set(webhookId, now);
    return { status: 200, duplicate: true };
  }

  if (data.status === "succeeded") {
    if (!Array.isArray(data.output) || data.output.length === 0) {
      return { status: 400, error: "Successful prediction has no output" };
    }
    job.status = "completed";
    job.result = { images: data.output };
    job.completedAt = now;
  } else {
    job.status = "failed";
    job.error = typeof data.error?.detail === "string" && data.error.detail
      ? data.error.detail
      : "Replicate prediction failed";
    job.completedAt = now;
  }

  jobQueue.set(jobId, job);
  predictionJobs.delete(data.id);
  seenWebhooks.set(webhookId, now);
  return { status: 200, duplicate: false };
}

module.exports = { dispatchReplicateWebhook };
