# 0038 — Annotation candidates are labelled by object identity

**Status: open, judo-meta-esm label gap (handoff 8.4).**

Source: model-reconstruction (SimpleOrderManagement), 2026-10-27.

## What happens

`update <TO> --schema appliedAnnotations` lists `hu.blackbelt.judo.meta.esm.namespace.impl.AnnotationImpl@68f710a0` (from `EsmUtils.getCandidateLabels`), and `create -t Annotation` prints the FQN `SimpleOrderManagement/annotations` without a name. `--set appliedAnnotations=dashboard` works.

## Expected / fix direction

judo-meta-esm: label annotations by their name in `getCandidateLabels`. CLI: FQN of an annotation by its name.
