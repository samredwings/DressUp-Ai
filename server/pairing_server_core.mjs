/**
 * Shared, dependency-free pairing service handler.
 *
 * The Deno entrypoint imports this function; Node's built-in test runner uses
 * the same handler to exercise registration, retry-safe status reads and ack.
 */
const TOKEN_PATTERN = /^[a-f0-9]{64}$/;
const RESULT_TTL_MS = 60 * 60 * 1000;
const MAX_BODY_BYTES = 8 * 1024;
const MAX_ACTIVE_PAIRINGS = 10_000;
const ALLOWED_TUNNEL_SUFFIXES = [
  "ngrok-free.app",
  "ngrok-free.dev",
  "ngrok.io",
  "ngrok.app",
  "trycloudflare.com",
  "loca.lt",
];

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store, max-age=0",
      pragma: "no-cache",
      "x-content-type-options": "nosniff",
    },
  });
}

function tokenFromRequest(request) {
  const match = /^Bearer ([a-f0-9]{64})$/i.exec(request.headers.get("authorization") || "");
  return match?.[1]?.toLowerCase() || null;
}

function validateTunnelUrl(raw) {
  if (typeof raw !== "string" || raw.length > 512) return null;
  let parsed;
  try {
    parsed = new URL(raw);
  } catch {
    return null;
  }
  if (parsed.protocol !== "https:") return null;
  if (parsed.username || parsed.password || parsed.port) return null;
  if (parsed.pathname !== "/" || parsed.search || parsed.hash) return null;
  const host = parsed.hostname.toLowerCase();
  if (!ALLOWED_TUNNEL_SUFFIXES.some((suffix) => host.endsWith(`.${suffix}`))) return null;
  return parsed.origin;
}

async function readBoundedText(request, maxBytes) {
  const reader = request.body?.getReader();
  if (!reader) return "";
  const chunks = [];
  let total = 0;
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > maxBytes) {
        await reader.cancel();
        throw new RangeError("Request body too large");
      }
      chunks.push(value);
    }
  } finally {
    reader.releaseLock();
  }
  const merged = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    merged.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return new TextDecoder("utf-8", { fatal: true }).decode(merged);
}

export function createPairingHandler({
  store = new Map(),
  now = () => Date.now(),
  ttlMs = RESULT_TTL_MS,
} = {}) {
  function pruneExpired(exceptToken = null) {
    const currentTime = now();
    for (const [token, value] of store.entries()) {
      if (token !== exceptToken && currentTime - value.createdAt > ttlMs) {
        store.delete(token);
      }
    }
  }

  return async (request) => {
    const url = new URL(request.url);
    const statusToken = request.method === "GET" && url.pathname === "/status"
      ? tokenFromRequest(request)
      : null;
    // Preserve the queried token long enough to return an explicit "expired"
    // response, instead of silently converting expiry into endless "waiting".
    pruneExpired(statusToken);

    if (request.method === "GET" && url.pathname === "/health") {
      return json({ status: "ok", service: "DressUp pairing", active_pairings: store.size });
    }

    if (request.method === "GET" && url.pathname === "/status") {
      const token = statusToken;
      if (!token) return json({ status: "error", message: "Unauthorized" }, 401);
      const data = store.get(token);
      if (!data) return json({ status: "waiting" });
      if (now() - data.createdAt > ttlMs) {
        store.delete(token);
        return json({ status: "expired", message: "Pairing result expired. Start Connect Free GPU again." });
      }
      // Do not consume the result on GET. Mobile networks can drop a response
      // after the server has processed it; repeated reads must return the same
      // registration until the client explicitly acknowledges receiving it.
      return json({
        status: "ready",
        endpoint_url: data.endpointUrl,
        gpu: data.gpu,
        timestamp: data.createdAt,
      });
    }

    if (request.method === "POST" && url.pathname === "/ack") {
      const token = tokenFromRequest(request);
      if (!token) return json({ status: "error", message: "Unauthorized" }, 401);
      const existed = store.delete(token);
      return json({ status: "ok", acknowledged: existed });
    }

    if (request.method === "POST" && url.pathname === "/register") {
      const declaredLength = Number(request.headers.get("content-length") || 0);
      if (declaredLength > MAX_BODY_BYTES) {
        return json({ status: "error", message: "Request body too large" }, 413);
      }

      let raw;
      try {
        raw = await readBoundedText(request, MAX_BODY_BYTES);
      } catch (error) {
        if (error instanceof RangeError) {
          return json({ status: "error", message: "Request body too large" }, 413);
        }
        return json({ status: "error", message: "Invalid request body" }, 400);
      }

      let body;
      try {
        body = JSON.parse(raw);
      } catch {
        return json({ status: "error", message: "Invalid JSON body" }, 400);
      }

      const token = typeof body?.code === "string" ? body.code.toLowerCase() : "";
      if (!TOKEN_PATTERN.test(token)) {
        return json({ status: "error", message: "Invalid pairing token" }, 400);
      }

      const endpointUrl = validateTunnelUrl(body.endpoint_url);
      if (!endpointUrl) {
        return json({ status: "error", message: "Endpoint must be a supported HTTPS tunnel origin" }, 400);
      }

      if (store.has(token)) {
        return json({ status: "error", message: "Pairing token already used" }, 409);
      }
      if (store.size >= MAX_ACTIVE_PAIRINGS) {
        return json({ status: "error", message: "Pairing service is busy" }, 503);
      }

      const gpu = typeof body.gpu === "string" ? body.gpu.slice(0, 80) : "Unknown";
      store.set(token, {
        endpointUrl,
        gpu: gpu.replace(/[\u0000-\u001f\u007f]/g, ""),
        createdAt: now(),
      });
      return json({ status: "ok", message: "Registered" });
    }

    return json({ status: "error", message: "Not found" }, 404);
  };
}
