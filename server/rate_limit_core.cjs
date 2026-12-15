function consumeRateLimit(timestamps, now, windowMs, maxRequests) {
  if (!Array.isArray(timestamps) || !Number.isFinite(now) || !Number.isFinite(windowMs) ||
      windowMs <= 0 || !Number.isInteger(maxRequests) || maxRequests < 1) {
    throw new TypeError("Invalid rate-limit inputs");
  }
  const recent = timestamps.filter(timestamp => Number.isFinite(timestamp) &&
    timestamp <= now && now - timestamp < windowMs);
  if (recent.length >= maxRequests) {
    const retryAfterSeconds = Math.max(1, Math.ceil((windowMs - (now - recent[0])) / 1000));
    return { allowed: false, timestamps: recent, retryAfterSeconds };
  }
  recent.push(now);
  return { allowed: true, timestamps: recent, retryAfterSeconds: 0 };
}

module.exports = { consumeRateLimit };
