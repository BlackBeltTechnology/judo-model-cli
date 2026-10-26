# scripts — repo-level build/verification helpers

| File | Purpose |
|------|---------|
| `check-esm-snapshot.sh` | Fails (exit 1, `error`/`fix`) when a judo-meta-esm snapshot jar in `$M2_REPO` (default `~/.m2/repository`) differs from `esm-snapshot.sha256`; prints `esm snapshot ok`. Gate of every migration step. See change: esm-authoring-api-migration (D10). |
| `esm-snapshot.sha256` | Recorded SHA-256 + provenance (branch, install time, last code commit) of `hu.blackbelt.judo.meta.esm.model-1.2.0-SNAPSHOT.jar`. Update only with the new build's commit. See change: esm-authoring-api-migration. |
