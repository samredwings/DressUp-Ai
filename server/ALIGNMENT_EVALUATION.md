# Garment alignment and warp evaluation

## Method

`garment_alignment.py` provides an optional inverse thin-plate-spline (TPS) alignment helper. Coordinates are pixel-space `(x, y)` with origin at the top-left. Both source-garment and target-person landmarks must use this exact canonical order:

1. `neck_left`
2. `neck_right`
3. `shoulder_left`
4. `shoulder_right`
5. `waist_left`
6. `waist_right`
7. `hem_left`
8. `hem_right`

Every point must be in bounds and have visibility >= 0.5. The helper rejects missing, misordered, duplicate, collinear, non-finite or numerically ill-conditioned control points. It fits an inverse TPS from target coordinates to source-garment coordinates. Pixels outside the target control-point convex hull are not extrapolated: they retain the prior resized-garment baseline. Invalid control points return that baseline with `used_tps=false` and an explicit `fallback_reason`.

The current Leffa DressCode predictor continues to use Leffa's learned flow-field alignment; this standalone TPS helper is not silently inserted into the model input path. It is available for controlled experiments and must only be enabled after a corpus comparison shows an improvement.

## Warp corpus

Keep `eval/warp-corpus/` local and out of Git. Its `manifest.jsonl` contains one row per case:

```json
{"case_id":"case-001","target_boundary_mask":"masks/target.png","baseline_boundary_mask":"masks/baseline.png","aligned_boundary_mask":"masks/aligned.png","reference_pattern_points":[[0,0],[10,0],[10,10],[0,10]],"baseline_pattern_points":[[0,0],[12,0],[12,12],[0,12]],"aligned_pattern_points":[[0,0],[10,0],[10,10],[0,10]]}
```

The evaluator reports boundary IoU for baseline and aligned outputs, plus mean relative pairwise pattern-distance error against reference annotations. It does not set a pass threshold. Visual review must inspect collars, sleeve boundaries, hems, logos/prints, extrapolation edges and fallback cases. Publish aggregate metrics and anonymized case IDs only; never publish personal source images.

Run:

```bash
python server/eval_warp.py --cases eval/warp-corpus
```

Synthetic tests validate TPS math, bounds/order/visibility checks, fallback behavior and metric calculations. They do not replace a curated, consented visual corpus.
