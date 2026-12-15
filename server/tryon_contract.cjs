const CANONICAL_CATEGORIES = new Set(["upper_body", "lower_body", "dresses"]);
const LEGACY_CATEGORY_ALIASES = Object.freeze({
  upper: "upper_body",
  lower: "lower_body",
});

function normalizeCategory(value) {
  if (value === undefined || value === null || value === "") return "upper_body";
  if (typeof value !== "string") return null;
  const canonical = LEGACY_CATEGORY_ALIASES[value] || value;
  return CANONICAL_CATEGORIES.has(canonical) ? canonical : null;
}

module.exports = { CANONICAL_CATEGORIES, LEGACY_CATEGORY_ALIASES, normalizeCategory };
