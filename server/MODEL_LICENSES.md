# Hosted try-on model and dataset licence review

Status: **personal non-commercial evaluation only; T-13 remains open until a consented holdout is evaluated. This is not a blanket rights clearance.**

This inventory records the assets currently selected by `server/DressUp_TryOn_Backend.ipynb` and the exact limitations established from their upstream metadata. A repository-level licence does not automatically license every checkpoint, training dataset, or dependency bundled by a model project.

## Pinned Leffa assets

The notebook pins the Leffa Hugging Face Space source revision to
`b4f9d0e44d9e97f6c39d6614d29c97034c06db5f` and the model repository revision to
`61d3390f444506f052feedb0b243cd5369c29c89`.

| Asset | Source / identity | Evidence | Status |
|---|---|---|---|
| Leffa source code | `franciszzj/Leffa` | Upstream repository includes an MIT licence | MIT for the repository code; retain attribution and licence text |
| DressCode VTON checkpoint | `virtual_tryon_dc.pth` | HF Xet SHA-256: `c42a83129b885528457a49f9bb9bcb02b5c96e8c7d007421e29e45c73ce626bf` | HF repository metadata labels the repository MIT; checkpoint training-data rights still require separate clearance |
| ATR human-parsing ONNX | `humanparsing/parsing_atr.onnx` | HF Xet SHA-256: `04c7d1d070d0e0ae943d86b18cb5aaaea9e278d97462e9cfb270cbbe4cd977f4` | Upstream Leffa repository licence is MIT; verify the original SCHP model/weight terms before redistribution |
| LIP human-parsing ONNX | `humanparsing/parsing_lip.onnx` | Pinned by repository revision, but a verified file SHA-256 is not yet recorded here | Pending explicit checksum and upstream weight-rights review |
| DensePose checkpoint | `densepose/model_final_162be9.pkl` | DensePose upstream repository licence is CC BY-NC 4.0 | **CC BY-NC 4.0: non-commercial use only, with attribution and licence notice. Personal use may fit the non-commercial field, but do not redistribute the asset or imply broader clearance.** |
| DensePose source | `facebookresearch/DensePose` | Upstream source repository is archived; its licence file is CC BY-NC 4.0 | **Non-commercial restriction** |
| OpenPose checkpoint | `openpose/body_pose_model.pth` | Pinned by repository revision, but a verified file SHA-256 and complete weight terms are not recorded here | Pending checksum and rights review |
| Stable Diffusion inpainting base | `stable-diffusion-inpainting/**` | Snapshot is pinned by the Leffa model repository revision; exact per-file hashes and applicable model licence need inventory | Pending explicit asset-level review |

## Training-data restriction

Leffa's README says the DressCode-trained VTON checkpoint is trained on DressCode. The DressCode dataset's published licence permits use only for **non-commercial academic research, teaching and publication by an accredited not-for-profit academic institution**. It is not a general personal-use licence, and the dataset terms also restrict adaptations and other works made using the dataset. Do not download or use the DressCode dataset for ordinary private/personal experimentation on the assumption that non-commercial means permitted. The Leffa model repository displays MIT metadata for the released checkpoint, but that metadata alone does not conclusively resolve the underlying training-data rights or every component in the inference stack. Treat the checkpoint as unresolved for ordinary personal use until the rights holder confirms the scope or a suitably licensed alternative is selected.

## Parser label contract verified from upstream Leffa source

The upstream Leffa `label_map` uses these indices:

- 0 background
- 1 hat
- 2 hair
- 3 sunglasses
- 4 upper clothes
- 5 skirt
- 6 pants
- 7 dress
- 8 belt
- 9/10 left/right shoe
- 11 head
- 12/13 left/right leg
- 14/15 left/right arm
- 16 bag
- 17 scarf
- 18 neck

The current DressCode mask helper keeps hair, head/face, hats, sunglasses, scarf, bags and shoes in the fixed/protected region; for upper-body and dress categories it also separates hands from arm regions using OpenPose. The helper dilates the replaceable clothing mask before combining it with the protected regions. This is a semantic parser/pose path, not an HSV/RGB skin-colour heuristic. It still needs the project-specific holdout evaluation required by T-13; source inspection alone is not proof of identity preservation.

## Personal non-commercial use profile

The project owner has specified personal, non-commercial use. This removes the need to prepare a Play Store/commercial release path for this work, but it does not override third-party licence terms. DensePose's CC BY-NC 4.0 terms permit non-commercial use subject to attribution and other conditions; the DressCode dataset licence is narrower (academic research/teaching/publication at an accredited not-for-profit institution) and is not automatically satisfied by private personal use. The public Leffa checkpoint's MIT repository metadata is encouraging but is not a legal opinion about the full rights chain. Do not download the DressCode training dataset or redistribute restricted assets without confirming their terms.

## T-13 evaluation implementation

`server/eval_masks.py` evaluates predicted garment masks against annotated ground-truth masks and protected identity masks. It reports per-category IoU and identity-preservation rate, records coverage groups (skin tone, body shape and pose), requires explicit evaluation consent metadata for real-person samples, rejects paths outside the private holdout directory, and emits aggregate metrics/sample IDs only. Unit tests use synthetic masks and do not count as a real-person holdout. Keep `eval/holdout/` local and out of Git; never commit source photographs or private consent records.

Example real-person manifest row (paths are local relative to the holdout folder):

```json
{"sample_id":"subject-001-front-top","source_kind":"self","consent":{"status":"granted","record_id":"local-consent-001","recorded_at":"2026-12-12T10:00:00Z","scope":["evaluation","personal-use"]},"coverage":{"skin_tone_group":"group-a","body_shape_group":"group-a","pose_group":"front"},"category":"upper_body","predicted_mask":"masks/subject-001-predicted.png","ground_truth_mask":"masks/subject-001-ground-truth.png","protected_mask":"masks/subject-001-protected.png"}
```

Run `python server/eval_masks.py --holdout eval/holdout --require-real-consented --require-coverage`. The evaluator defines and reports metrics; it deliberately does not invent a pass threshold or claim demographic fairness from synthetic fixtures.

## T-13 release gates still outstanding

1. Supply a documented, consented holdout set spanning skin tones, body shapes, poses and garment categories. Record consent/provenance and usage scope without committing private photographs to Git.
2. Run the implemented evaluator against that authorized holdout and publish aggregate per-category IoU and identity-preservation metrics plus failure IDs, without exposing source photographs. Synthetic unit fixtures are not a substitute.
3. Record verified SHA-256 checksums and licence/terms for every model file, including LIP, OpenPose, DensePose and Stable Diffusion components.
4. Resolve whether the released DressCode checkpoint may be used for ordinary private personal use despite the narrower DressCode dataset terms; do not use the dataset itself outside its academic-only scope.
5. Keep all uses non-commercial, retain DensePose CC BY-NC attribution, and do not redistribute restricted assets. Commercial clearance is out of scope for this personal-use project.

**Do not mark T-13 complete, advertise commercial clearance, or proceed to T-14's alignment acceptance gate until these conditions are resolved.**

## Upstream references

- Leffa repository and README: https://github.com/franciszzj/Leffa
- Leffa model repository: https://huggingface.co/franciszzj/Leffa
- DressCode dataset licence: https://github.com/aimagelab/dress-code/blob/main/LICENCE
- DressCode dataset README: https://github.com/aimagelab/dress-code
- DensePose source and licence: https://github.com/facebookresearch/DensePose
- SCHP source: https://github.com/GoGoDuck912/Self-Correction-Human-Parsing

