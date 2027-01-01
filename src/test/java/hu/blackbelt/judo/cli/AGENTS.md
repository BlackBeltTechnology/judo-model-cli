# cli (tests) — client/daemon tests

| File | Purpose |
|------|---------|
| `ArgsProtocolTest.java` | `JudoModelClient.encodeArgs` → `JudoModelServer.parseArgs` round trip: newlines, CR, backslashes, quotes, empty and blank args verbatim (0027). See change: esm-authoring-api-migration. |
| `ClientArgsTest.java` | `JudoModelClient.absoluteDirArgs`: relative paths of `discard --from`, `merge` (positional, `--base`, `--mine-aird`, `--theirs-aird`, `--base-aird`) and `transform -o` / `--model-dir` become absolute, also in `--opt=value` form. `-o` of other commands stays as typed. |
| `DerivedModelStatusTest.java` | Missing / broken PSM: `server status` (`missing`, `failed`, `modelProblems`), found after `transform`, broken file read again only after change; `--where` value with line breaks. See change: JNG-6544, JNG-6545. |
