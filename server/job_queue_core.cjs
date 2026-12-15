const DEFAULT_MAX_PROCESSING_MS = 15 * 60 * 1000;

function reclaimStuckJobs(jobQueue, now = Date.now(), maxAgeMs = DEFAULT_MAX_PROCESSING_MS) {
  if (!(jobQueue instanceof Map)) throw new TypeError("jobQueue must be a Map");
  if (!Number.isFinite(now) || !Number.isFinite(maxAgeMs) || maxAgeMs <= 0) {
    throw new RangeError("now and maxAgeMs must be finite, and maxAgeMs must be positive");
  }

  const reclaimed = [];
  for (const [id, job] of jobQueue.entries()) {
    const createdAt = Number(job?.createdAt);
    if (job?.status !== "processing" || !Number.isFinite(createdAt) || now - createdAt < maxAgeMs) continue;

    job.status = "failed";
    job.error = "Provider timed out before returning a result";
    job.completedAt = now;
    jobQueue.set(id, job);
    reclaimed.push({ id, backend: job.backend || "unknown", ageMs: Math.max(0, now - createdAt) });
  }
  return reclaimed;
}

module.exports = { DEFAULT_MAX_PROCESSING_MS, reclaimStuckJobs };
