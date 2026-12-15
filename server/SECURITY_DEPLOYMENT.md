# Express API secure deployment

`server/index.js` is a separate API backend; it is not the Deno notebook-pairing service. Protected routes fail closed until a bearer token of at least 32 bytes is configured.

## Required environment

Generate a unique API token outside source control, for example:

```sh
openssl rand -hex 32
```

Set:

- `API_ACCESS_TOKEN` — required; send it as `Authorization: Bearer <token>` from trusted clients.
- `PUBLIC_URL` — this Express service's public HTTPS origin; required when using Replicate webhooks.
- `REPLICATE_API_KEY` — optional provider credential.
- `REPLICATE_WEBHOOK_SECRET` — optional Replicate `whsec_...` signing secret; webhook processing fails closed unless correctly configured.
- `REPLICATE_IDMVTON_VERSION` / `REPLICATE_OOTDIFFUSION_VERSION` — exact 64-character provider version hashes; placeholder versions have intentionally been removed.
- `FAL_KEY` — optional Fal.ai provider credential.
- `RUNPOD_API_KEY` and `RUNPOD_ENDPOINT_ID` — optional RunPod configuration.
- `MAX_PROCESSING_MS` — stale processing-job deadline; defaults to 900000 ms (15 minutes), bounded to 1–60 minutes.
- `PROVIDER_REQUEST_TIMEOUT_MS` — provider HTTP timeout; defaults to 30000 ms, bounded to 5–120 seconds.
- `TRUST_PROXY_HOPS` — number of known reverse-proxy hops in front of Express; defaults to `0` (no proxy trust). Set only to the exact trusted hop count, from 1 to 5.

Never commit real values or include them in logs, screenshots, or support bundles.

## Security behavior

- API-token verification occurs before JSON body parsing and uses constant-time comparison.
- JSON requests are size limited and compressed request bodies are rejected.
- Try-on input must be bounded JPEG/PNG/WebP base64 data; categories, sample counts and descriptions are validated.
- API routes are rate limited and concurrent work is capped.
- User-supplied webhook destinations are not accepted, avoiding callback SSRF.
- Replicate webhook signatures use the provider's `webhook-id`, `webhook-timestamp`, and `webhook-signature` headers, a five-minute timestamp window and replay detection.
- `POST /tryon/batch` returns `501` until actual batch queueing exists; it no longer claims to create placeholder jobs.

## Remaining production work

The job queue, prediction index, result cache, rate buckets and webhook replay IDs are process-local `Map` objects. **Deploy exactly one Express replica** until a shared durable store/queue is implemented. A restart loses active jobs and their lookup state; multi-replica deployments can return false 404s or duplicate paid work. The startup log calls out this single-replica assumption. Rate-limited responses include `Retry-After`; configure `TRUST_PROXY_HOPS` only when the exact trusted reverse-proxy chain is known. Add a shared adapter and test cross-replica delivery before horizontal scaling.
