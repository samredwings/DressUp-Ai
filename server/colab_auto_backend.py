"""Authenticated Flask API for the DressUp-AI Colab Leffa runtime."""
from __future__ import annotations

import hmac
import re
import time
from collections import defaultdict, deque
from threading import Lock
from typing import Any

PAIRING_TOKEN_RE = re.compile(r"^[a-f0-9]{64}$")
MAX_REQUEST_BYTES = 18 * 1024 * 1024
RATE_LIMIT_REQUESTS = 12
RATE_LIMIT_WINDOW_SECONDS = 60


def create_app(runtime: Any, pairing_token: str):
    """Create the mobile API after the real VTON model has loaded successfully."""
    from flask import Flask, jsonify, request

    if not PAIRING_TOKEN_RE.fullmatch(pairing_token or ""):
        raise ValueError("A valid 256-bit pairing token is required")
    if runtime is None or not callable(getattr(runtime, "process", None)):
        raise TypeError("A loaded garment-conditioned try-on runtime is required")

    app = Flask(__name__)
    app.config["MAX_CONTENT_LENGTH"] = MAX_REQUEST_BYTES
    app.config["JSON_SORT_KEYS"] = False
    request_times: dict[str, deque[float]] = defaultdict(deque)
    request_times_lock = Lock()

    def is_authenticated() -> bool:
        supplied_header = request.headers.get("Authorization", "")
        if not supplied_header.startswith("Bearer "):
            return False
        supplied_token = supplied_header[7:]
        if not PAIRING_TOKEN_RE.fullmatch(supplied_token):
            return False
        return hmac.compare_digest(pairing_token, supplied_token)

    def is_rate_limited() -> bool:
        now = time.monotonic()
        client_ip = request.remote_addr or "unknown"
        with request_times_lock:
            if len(request_times) > 2048:
                for old_ip in list(request_times.keys()):
                    bucket = request_times[old_ip]
                    while bucket and now - bucket[0] > RATE_LIMIT_WINDOW_SECONDS:
                        bucket.popleft()
                    if not bucket:
                        request_times.pop(old_ip, None)
            bucket = request_times[client_ip]
            while bucket and now - bucket[0] > RATE_LIMIT_WINDOW_SECONDS:
                bucket.popleft()
            if len(bucket) >= RATE_LIMIT_REQUESTS:
                return True
            bucket.append(now)
        return False

    @app.errorhandler(413)
    def request_too_large(_error):
        return jsonify({"error": "Request body too large"}), 413

    @app.get("/")
    def home():
        return jsonify({"status": "running", "service": "DressUp Leffa try-on backend"})

    @app.get("/health")
    def health():
        return jsonify({"status": "ok", "model": "Leffa DressCode VTON", "ready": True})

    @app.post("/tryon")
    def tryon():
        if not is_authenticated():
            return jsonify({"error": "Unauthorized"}), 401
        if is_rate_limited():
            return jsonify({"error": "Rate limit exceeded"}), 429
        payload = request.get_json(silent=True)
        if not isinstance(payload, dict):
            return jsonify({"error": "Invalid JSON request"}), 400
        person = payload.get("human_img")
        garment = payload.get("garment_img")
        category = payload.get("category", "upper_body")
        seed = payload.get("seed")
        if not person or not garment:
            return jsonify({"error": "human_img and garment_img required"}), 400
        if seed is not None and (isinstance(seed, bool) or not isinstance(seed, int) or not 0 <= seed < 2**31):
            return jsonify({"error": "Seed must be an integer between 0 and 2147483647"}), 400
        try:
            result = runtime.process(person, garment, category, seed)
            return jsonify(result), 200
        except ValueError as exc:
            return jsonify({"error": str(exc)}), 400
        except Exception:
            app.logger.exception("Garment-conditioned try-on failed")
            return jsonify({"error": "Try-on inference failed; no fallback image was generated"}), 422

    return app

