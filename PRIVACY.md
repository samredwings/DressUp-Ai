# DressUp AI privacy and personal-use data flow

**Scope:** private, non-commercial use. This document describes the repository's current code paths; it is not a legal compliance certification. Cloud-provider terms and regions can change independently of this app.

## Before a hosted try-on

Hosted processing is off by default. When it is enabled, the user must check an explicit consent box before the try-on button becomes available. The app discloses that both selected images leave the device, names the connected service choices, explains that provider-side retention is outside DressUp's control, and states the local history retention period. Local preview does not upload the images.

## Data-flow map

| Stage / processor | Data and purpose | Region | Retention / deletion |
|---|---|---|---|
| Android device (photo picker and app process) | Selected person and garment images are opened as content URIs, decoded to bitmaps and processed in memory. Original photos are not copied into the app's history directory. | User's device | Persisted URI read grants remain while the app needs access; Delete all local data releases all persisted URI grants. |
| Android upload encoder | Remote images are resized and re-encoded as JPEG before base64 transport. Re-encoding does not copy EXIF/GPS metadata from the source file. | User's device | Encoded payloads exist in memory for the request; no local upload-payload file is created. |
| Self-hosted PC / user's own GPU | Receives the two JPEG images for inference when selected. | User-controlled; DressUp cannot determine it | Server/operator controls logs, memory and any disk retention. |
| Google Colab | Receives images for GPU inference when selected. | Google-managed; exact region is not selected or verified by this app | Colab session and provider terms control retention. DressUp cannot delete provider-side copies. |
| ngrok tunnel (when used to expose a self-hosted PC or notebook) | Routes encrypted inference traffic and connection metadata to the selected endpoint. | Provider-managed; not selected or verified by this app | Tunnel provider terms and logs control retention; DressUp cannot delete tunnel-provider records. |
| Kaggle | Receives images for GPU inference when selected. | Kaggle-managed; exact region is not selected or verified by this app | Kaggle session and provider terms control retention. DressUp cannot delete provider-side copies. |
| Hugging Face Space / inference service | Receives images for inference when selected. | Hugging Face-managed; exact region is not selected or verified by this app | Hugging Face service terms control retention. DressUp cannot delete provider-side copies. |
| Optional hosted API (`server/index.js`) | Authenticated API accepts image data URIs and forwards them to the configured Replicate, Fal.ai or RunPod backend. | Depends on the server host and selected provider; not pinned in this repository | API job metadata is in memory for up to 24 hours; result references are cached in memory for the configured TTL (default 1 hour). The provider controls its own copies and retention. |
| Pairing service (`server/pairing_server.js`) | Pairing code, endpoint URL and status/acknowledgement metadata; it does not receive try-on images. | Deno Deploy region is provider-managed and not selected here | In-memory pairing state expires according to the service's configured grace/expiry window. |
| Local result/history store | Generated result JPEG is stored in app-private `filesDir/tryon_history`; Room stores result URI, selected source content-URI strings, backend label and timing metadata. | User's device | History rows and result files are purged after 30 days by the daily cleanup worker. Users can delete all local data immediately. |
| Local wardrobe | Wardrobe entries store names, categories and source content-URI references, not a duplicate of the original photo. | User's device | Remains until the user removes entries or uses Delete all local data. |
| Local model/cache files | Downloaded pose and segmentation models and model-cache metadata. These are not user photos. | User's device | Model-cache cleanup removes stale tracked models after 30 days; Delete all local data removes model files and cache contents. |
| Application/server logs | Android logs contain operational state; the API returns an opaque request ID. Server error logs record request ID and error type, not request bodies, image bytes, bearer tokens or provider error text. | Device/server host | Standard host/platform log retention applies; no custom log archive is configured by this repository. |

## Retention and deletion

- Local try-on history rows and result JPEGs: 30 days, cleaned by daily WorkManager task.
- Temporary cache files: 7 days.
- Downloaded pose/segmentation models: removed after 30 days without a model access/check; abandoned partial downloads: 7 days. Tracked model-cache metadata follows the 30-day stale policy.
- Optional API server: in-memory result references default to a 1-hour TTL; completed job metadata is removed after 24 hours. No source image bytes are intentionally persisted in the API job map.
- Wardrobe references: until manually removed or Delete all local data is used.
- Delete all local data removes history/result files, Room wardrobe/history/model-cache rows, downloaded model files, app cache contents, wardrobe/model/self-hosted preferences, persisted photo URI grants and in-memory GPU credentials/endpoints.
- Delete all local data cannot recall photos already transmitted to Colab, Kaggle, Hugging Face, Replicate, Fal.ai, RunPod or a self-hosted server. Users must use the selected provider's own deletion controls or support channel for provider-side copies.

## Metadata and logs

The app re-encodes decoded bitmaps as JPEG before remote upload, which strips source EXIF and GPS metadata. The original selected image remains in the user's chosen document/media provider and is not modified by DressUp. Request IDs are opaque and bounded to 80 safe characters; invalid caller-supplied values are replaced. Request bodies are not logged.

## User responsibilities and limitations

Use only photos you own or have permission to process. Obtain permission from every identifiable person in a photo. Use HTTPS for remote endpoints; unencrypted HTTP should be limited to a trusted local network. Do not upload private images to a hosted provider unless you accept that provider's current terms, processing region and retention policy. For maximum control, use a self-hosted GPU on a device/network you administer. This app does not currently offer a provider-side deletion API or a verified provider-region selector.

## Review still required

The code can describe its own retention behaviour, but this file is not a jurisdiction-specific privacy review. Before distributing the app to other people, identify the operator, hosting region, each processor's current terms, a private reporting contact and a qualified privacy reviewer for the relevant jurisdictions. Store data-safety forms are out of scope for this personal-use build.
