# Colab pairing service deployment

The Android app and Colab notebook use the small Deno service in `pairing_server.js` to exchange a one-time HTTPS tunnel URL. This service is separate from the Leffa inference API: it stores only a random pairing token, a validated tunnel origin and a short GPU label. It never receives person or garment images.

## Deploy and configure

1. Deploy `server/pairing_server.js` and `server/pairing_server_core.mjs` as a Deno Deploy application. The app entrypoint is `pairing_server.js`.
2. Open the deployed `/health` URL. It must return JSON with `status: "ok"` before attempting the notebook setup.
3. Set the deployed service origin in the notebook's `MANUAL_PAIRING_SERVER` field when running manually. For Android builds, pass `-PpairingServerUrl=https://your-service.example` to Gradle, or set `DRESSUP_PAIRING_SERVER` in the build environment. The value is injected into the shared `BuildConfig.PAIRING_SERVER` used by Colab, Kaggle and auto-connect. Keep the origin HTTPS and do not append `/health` or `/register`.
4. Run `cd server && npm run check && npm test` to validate the Deno handler and its Node-compatible tests before deployment.

## Pairing lifecycle

The app creates a cryptographically random 256-bit token and passes it to Colab in the URL fragment. Colab checks `/health` before compiling dependencies or downloading model assets, then starts the authenticated Leffa API and ngrok tunnel. It checks the public tunnel's `/health` endpoint before registering its origin.

The app polls `/status` for up to 45 minutes. A successful status response is retry-safe: it remains available until the app has validated the endpoint and sends `POST /ack`. Unacknowledged registrations expire after 60 minutes. Registration accepts only HTTPS origins from the allowlisted tunnel providers in `pairing_server_core.mjs`.

The Deno service is a separate deployment; pushing code to GitHub does not automatically update an already-deployed pairing service unless that deployment is configured to track this repository and entrypoint. The app and notebook now fail early with a clear health-check error when the configured service is not reachable. The app no longer defaults to the retired Deno Deploy Classic URL: without a configured HTTPS origin, the GPU connection action explains how to set one instead of making a request to a dead endpoint.
