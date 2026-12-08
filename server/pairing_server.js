/**
 * DressUp one-time notebook pairing service.
 *
 * The app generates a 256-bit bearer token and embeds it in the notebook URL
 * fragment. The notebook registers its HTTPS tunnel. Status reads are
 * retry-safe; the app explicitly acknowledges a received registration.
 */
import { createPairingHandler } from "./pairing_server_core.mjs";

Deno.serve(createPairingHandler());
