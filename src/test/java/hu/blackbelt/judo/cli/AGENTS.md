# cli (tests) — client/daemon tests (rows for files added since this file was created)

| File | Purpose |
|------|---------|
| `ArgsProtocolTest.java` | `JudoModelClient.encodeArgs` → `JudoModelServer.parseArgs` round trip: newlines, CR, backslashes, quotes, empty and blank args verbatim (0027). See change: esm-authoring-api-migration. |
| `DerivedModelStatusTest.java` | Missing / broken PSM: `server status` (`missing`, `failed`, `modelProblems`), found after `transform`, broken file read again only after change; `--where` value with line breaks. See change: JNG-6544, JNG-6545. |
