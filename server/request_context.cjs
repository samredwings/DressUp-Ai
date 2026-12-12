const { randomUUID } = require("node:crypto");

const SAFE_REQUEST_ID = /^[A-Za-z0-9._-]{1,80}$/;

function attachRequestContext(req, res, next) {
  const supplied = typeof req.get === "function"
    ? req.get("x-request-id")
    : req.headers?.["x-request-id"];
  const requestId = typeof supplied === "string" && SAFE_REQUEST_ID.test(supplied)
    ? supplied
    : randomUUID();
  req.requestId = requestId;
  res.set("x-request-id", requestId);
  next();
}

module.exports = { attachRequestContext, SAFE_REQUEST_ID };
