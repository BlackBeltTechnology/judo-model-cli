## Context

The CLI has two sources of derived models:
1. **Official**: `generated-resources/model/` - created by Maven build, watched by DerivedModelWatcher
2. **Experimental**: `cli-generated/` or custom `-o` path - created by CLI transform, not watched

File watchers ensure that external changes (user saves in Designer, Maven build runs) take precedence in memory.

## Goals

- `discard --derived` resets to official Maven build state
- `transform --load` loads experimental CLI-generated models
- Clear separation between "official" and "experimental" model sources

## Non-Goals

- Auto-reload as default (explicit `--load` is clearer)
- Watching `cli-generated/` directory (experimental models are transient)

## Decisions

### Decision 1: Remove `--from` from `discard --derived`

**What**: Remove the `--from <path>` option from `discard --derived`

**Why**:
- `discard --derived` should always reset to official state
- Loading from arbitrary paths is the job of `transform --load`
- Simpler mental model: discard = reset, transform --load = experiment

### Decision 2: Two separate model loading methods

**What**:
- `reloadOfficialDerivedModels()` - loads from `generated-resources/model/`
- `loadExperimentalDerivedModels(path)` - loads from specified path

**Why**:
- Clear separation of concerns
- `discard --derived` calls official method
- `transform --load` calls experimental method with output path

### Decision 3: `--load` is opt-in

**What**: `transform` does not auto-reload; user must specify `--load`

**Why**:
- Explicit is better than implicit
- CI/CD scripts that just generate files don't need reload
- User knows when they want to query vs just generate

## Implementation

### JudoModelServer changes

```java
// For discard --derived (official models)
public void reloadOfficialDerivedModels() {
    customDerivedModelPath = null;  // Clear any experimental path
    modelSchemaRegistry.invalidateAll();
    setupModelLoaders();  // Will use generated-resources/model/
}

// For transform --load (experimental models)
public void loadExperimentalDerivedModels(Path experimentalPath) {
    customDerivedModelPath = experimentalPath;
    modelSchemaRegistry.invalidateAll();
    setupModelLoaders();  // Will use experimentalPath
}
```

### setupModelLoaders changes

```java
private void setupModelLoaders() {
    Path derivedModelsDir = projectRoot.resolve(
        "application/model/target/generated-resources/model"
    );

    Path loadDir;
    if (customDerivedModelPath != null) {
        // Experimental mode: use custom path, fallback to official
        loadDir = customDerivedModelPath;
    } else {
        // Official mode: only use generated-resources/model/
        loadDir = derivedModelsDir;
    }

    // ... setup loaders with loadDir as primary, derivedModelsDir as fallback
}
```

## Migration

- `discard --derived --from <path>` → `transform -o <path> --load`
- `discard --derived` behavior changes (now only loads official models)
