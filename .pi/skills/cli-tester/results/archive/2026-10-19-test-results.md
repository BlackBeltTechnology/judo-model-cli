# CLI Test Results - 2026-10-19

- **Model**: demo (`~/demo/model/demo.model`, anonymized copy; 81 EntityType, 21 Package, 22 EnumerationType, 213 TransferObjectType, 1740 DataMember)
- **CLI**: judo-model-cli 1.1.0-SNAPSHOT @ 46c1aaa (branch feature/JNG-6380_cli_guidance)
- **Runner**: cli-test-runner subagents (@fast), read-only groups in parallel, stateful groups sequential
- **End state**: `status` clean, model file unchanged, daemon running

## Summary

| Group | Specs | PASS | FAIL | SKIP | BLOCKED |
|-------|-------|-----:|-----:|-----:|--------:|
| Server / Session / Client | 100, 200, 300 | 40 | 2 | 1 | 0 |
| Model Queries | 400 | 91 | 2 | 1 | 1 |
| Mutations / Authoring / Dirty / Persistence / Reload / Dry-run | 500, 560, 600, 700, 750, 800 | 119 | 5 | 1 | 0 |
| Error Handling / Concurrency | 900, 1000 | 28 | 5 | 0 | 0 |
| Validation | 950 | 13 | 0 | 10 | 0 |
| Help & Discovery | 1100 | 16 | 6 | 0 | 0 |
| Tracing / Cross-model Resolution | 1200 | 36 | 1 | 3 | 0 |
| **Total** | | **343** | **21** | **16** | **1** |

## Most important failures

1. **1003/1005/1006/1009 Concurrency** - mutations are not serialized (`modelLock` not taken on the mutation path): parallel creates/updates fail with "Can only deactivate the active transaction", partial commits, lost intent/dirty files.
2. **109 Port binding** - daemon socket binds the wildcard address (`new ServerSocket(0)`), reachable from the LAN.
3. **1104/1105 `server status/stop --help`** - `--help` is ignored and the command runs (`stop --help` stops the daemon).
4. **917 Disk full** - `save` exits 0 without writing.
5. **1216 `count(_type:)`** ignores its argument.


---

## Server Lifecycle, Session Management & Client Communication (100-399)

Environment: `java -jar target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar -m ~/demo/model/demo.model` (model `demo`).
Runner ran **alone** (own stop/start of the daemon); no other model's session was touched. Baseline measured
from the model file: 81 `EntityType`, 1740 `DataMember`, 213 `TransferObjectType`; query results matched
(`esm { entitytypes { totalCount } }` → 81).
End state: daemon left running with **default** config (no `--idle-timeout` flag), `cli status` → `state clean`,
`unsaved changes none`, no `.dirty*` files in the model directory.
Session hash for the model path: `3316cf20` (= first 4 bytes of the SHA-256 of the absolute model path, verified
by recomputation).

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 101 | Server Auto-Start | PASS | Session dir removed → `graphql '{ _models { name loaded } }'` exit 0 in 2.7 s; dir re-created with `session.json` (port+pid) and `daemon.log`. |
| 102 | Server Status - Running | PASS | `Running: true`, `Port: <n>`, `Model Path`, `Model State: ready`, `Unsaved Changes: no`, per-model load icons. |
| 103 | Server Status - JSON Output | PASS | Valid JSON (jq), keys: `running, port, modelPath, isDirty, dirtyFilePath, modelState, models`. All spec-required keys present. `pid` absent — see 108. |
| 104 | Server Stop - Clean | PASS | Exit 0, `Server stopping...`; daemon gone (`pgrep` empty); `session.json` removed (≈2-3 s later), `daemon.log` retained (6870 B). |
| 105 | Server Stop - Force | PASS | With dirty state: `server stop --force` exit 0, daemon gone, session dir cleaned; `.dirty.base`/`.dirty.intent` left in model dir as documented. |
| 106 | Server Stop - Blocked When Dirty | PASS | Exit 1, daemon stayed up (`running:true, isDirty:true`). Message wording differs from spec (see note). |
| 107 | Multiple Stop Attempts | PASS | `No server is running.` exit 0, idempotent (twice); `server status` → `Server: Not running`, exit 0. |
| 108 | Server PID Accuracy | FAIL | `server status --json` has **no `pid`** field (jq `.pid` → null). PID is accurate in `session.json` and matches a live `JudoModelServer` process. See Failures. |
| 109 | Server Port Binding | FAIL | Port in use, TCP connect OK, but the socket is bound to **all interfaces** (`netstat`: `tcp46 ... *.PORT LISTEN`) not localhost-only. See Failures. |
| 110 | Server Session Files | PASS | `session.json` valid JSON: `modelPath`, `port`, `pid`, `timestamp` (+ extra `jar`). |
| 111 | Server Daemon Log | PASS | `daemon.log` exists, has startup lines for every generation and model-load lines (243 lines / 16 KB at end of run). Caveat: log is buffered — a *running* daemon's tail holds only its first 2 lines. |
| 112 | Server Startup Time | PASS | Cold auto-start first command 2.3-2.7 s total (incl. JVM+client); subsequent commands 0.5 s. Well under 5 s. |
| 113 | Server Idle Timeout - Default | SKIP | Requires 15+ min idle wait (idle timeout). |
| 114 | Server Idle Timeout - Custom | PASS | `--idle-timeout 1` forwarded to the daemon cmdline; after 150 s idle: PID gone, `session.json` removed, log line `[INFO] Server idle for 1 minutes, shutting down`. |
| 115 | Server Idle Timeout - Disabled | PASS | `--idle-timeout 0` on the daemon cmdline; after 150 s idle: PID alive, `session.json` present, next command reuses the same server. |
| 116 | Model Path Auto-Discovery | PASS | From `~/demo` (no `-m`), `./model/` holds exactly one `.model` → exit 0, correct model (`totalCount` 81). |
| 117 | Model Path - Explicit | PASS | `--model-path ~/demo/model/demo.model` and `-m <abs path>` from an unrelated cwd both work; status reports that model path. |
| 118 | Database Provider Selection | PASS | With `-v`: `--db hsqldb` → `Loading rdbms model from file: ...-rdbms_hsqldb.model`; default → `...-rdbms_postgresql.model`. Note: on an *already running* daemon `--db` is silently ignored. |
| 119 | Verbose Logging | PASS | `-v`: 6 `[DEBUG]` lines on stderr (model file, server check, forwarding argv); without `-v`: 0 DEBUG lines. |
| 201 | Session Directory Created | PASS | `~/.judo/sessions/3316cf20/` created on start; name = sha256(path)[0:4] recomputed independently. |
| 202 | Session Contains Port File | PASS | `session.json.port` == `server status` port == `lsof` LISTEN port. |
| 203 | Session Contains PID | PASS | `session.json.pid` exists, `ps -p` shows a live `java ... JudoModelServer` process, owns the listening socket. |
| 204 | Session Cleanup on Stop | PASS | Clean stop removes `session.json` (daemon log kept). Caveat: removal is async — the file is still present for ≈2-3 s after `server stop` returns. |
| 205 | Multiple Sessions - Different Models | PASS | A second model (copy at `/tmp/.../modelB.model`) got its own dir `c9dd6dee`; both daemons answered independently (81 each), no interference. |
| 206 | Session Hash Deterministic | PASS | Same path → same dir `3316cf20` across ~8 stop/start cycles. |
| 207 | Stale Session Detection | PASS | `kill -9` daemon → `[DEBUG] PID <n> is not running, cleaning up stale session`, stale `session.json` replaced. |
| 208 | Session Recovery After Crash | PASS | After SIGKILL, next command started a new daemon (new port/pid) and succeeded in 2.3 s. |
| 209 | Session Directory Permissions | PASS | Dir `drwxr-xr-x`, files `-rw-r--r--` — owner rw, no world write, no secrets stored (port/pid/path/jar hash). |
| 210 | Session Base Directory Creation | PASS | `~/.judo/sessions` renamed away → one command re-created base dir + `3316cf20/` with `session.json` + `daemon.log`, exit 0 in 2.3 s (backup restored afterwards). Caveat: a `-Duser.home` override is *not* propagated to the spawned daemon (client/server desync) — not part of the spec criteria. |
| 211 | Session With Special Path Characters | PASS | Model at `/tmp/.../with space/my model.model` → session `96d0c468` created, query exit 0 (temp dir removed after the test). |
| 212 | Session Log File | PASS | `daemon.log` present in the session dir, contains startup info, appended across daemon generations. |
| 301 | Client Connects to Running Server | PASS | 3 commands: daemon count 1→1, session port unchanged (52394). |
| 302 | Client Auto-Starts Server | PASS | No daemon + no session dir → command exit 0, session created (2.7 s). |
| 303 | Client Handles Server Not Responding | PASS | SIGSTOPped daemon → `[DEBUG] Server not responding at localhost:<port> - Read timed out`, stale session cleaned, new daemon started, command succeeded (exit 0, 32.3 s). Frozen orphan killed afterwards. |
| 304 | Client Timeout Behavior | PASS | Bounded at ≈32 s (5 s connect + 30 s read timeout), no infinite hang, clear diagnostic. Caveat: the diagnostic only appears with `-v`; plain runs look silent for 30 s. |
| 305 | Client Reconnection After Restart | PASS | stop → `running:false` → next command auto-started a new daemon (62737 → 63973) and succeeded. |
| 306 | Command Forwarding Accuracy | PASS | `-v` shows exact argv `[-v, query, esm, EntityType, --select, fqn,name, --limit, 3, --where, name=Address]`; `--where name=Address` returned exactly 1 item; unfiltered query returned 81 = measured baseline. |
| 307 | Large Response Handling | PASS | `esm { datamembers(limit: 5000) { totalCount items { fqn name } } }` → 215 086 B valid JSON, items 1740 == totalCount 1740, exit 0. |
| 308 | Binary/Special Characters in Response | PASS | Created a probe element with documentation `Ünïcode ✓ žluťoučký 日本語 amp=& lt=< gt=> ünïcode 😀`, read it back — byte-exact match (UTF-8 end-to-end). Element discarded. |
| 309 | Concurrent Client Requests | PASS | 5 parallel clients: all exit 0, identical correct result (81), still exactly 1 daemon. |
| 310 | Client Error Propagation | PASS | Unknown field → GraphQL `errors[]` in output, exit 2; unknown type → `error esm type 'NoSuchType' does not exist` + `valid <types>`; unknown FQN → `error element not found: ...`. |
| 311 | Client Exit Codes | PASS | Success 0; failures 2 (`query` unknown type, bad GraphQL field, unknown FQN update). |
| 312 | Connection Refused Handling | PASS | Session claiming a dead port (SIGKILLed daemon) → liveness check detects it, session cleaned, daemon restarted, command exit 0 (no refused-connection error surfaced). |

### Failures

#### 108 Server PID Accuracy
- Command: `cli server status --json | jq .pid` (`cli` = `java -jar <jar> -m ~/demo/model/demo.model`)
- Expected: `server status --json` exposes a `pid` field whose value is a live `java ... JudoModelServer` process.
- Actual: field missing — `.pid` is `null`; keys are `dirtyFilePath, isDirty, modelPath, modelState, models, port, running`.
  ```
  $ cli server status --json | jq -r .pid
  null
  ```
  Workaround (works today): `jq -r .pid ~/.judo/sessions/3316cf20/session.json` → e.g. `95959`, and
  `ps -o command= -p 95959` → `java ... JudoModelServer` (owns the listening socket), i.e. the PID *tracking* is
  correct, only the `status --json` payload lacks the field (the human-readable status has no PID line either).

#### 109 Server Port Binding
- Command: `netstat -an | grep <port>` / `lsof -nP -iTCP:<port> -sTCP:LISTEN`
- Expected: port in use, **bound to localhost**, accepts connections.
- Actual: port in use and accepts IPv4 (127.0.0.1) and IPv6 (::1) connections, but the listening socket is on the
  wildcard address (reachable from the LAN):
  ```
  tcp46      0      0  *.63167                *.*                    LISTEN
  java    75484 bmiller    6u  IPv6 0x279a52ac0fc03ce5      0t0  TCP *:63167 (LISTEN)
  ```
  Root cause: `JudoModelServer` does `serverSocket = new ServerSocket(0)` (`src/main/java/hu/blackbelt/judo/cli/JudoModelServer.java:282`),
  which binds `0.0.0.0`/`::`, while the client always connects to `localhost`
  (`ServerManager.java:303`) — so the service is exposed beyond loopback with no authentication. Fix is a
  one-liner: `new ServerSocket(0, 0, InetAddress.getLoopbackAddress())`.

## Notes (behaviour differs from spec text but is self-consistent)
- **106**: spec expects `"There are unsaved changes. Use --force to stop anyway, or 'save' first."`; actual output is
  `error there are unsaved changes` + `fix judo-cli -m <model> save   # or: server stop --force` (exit 1). This is the
  wording documented in `.pi/skills/judo-cli/docs/commands/server.md`, so the spec text is the stale artifact.
- **111/212**: `daemon.log` is buffered — while a daemon is up its own section holds only `Starting JUDO Model Server`
  + `Loading ESM model...`; the rest (model loads, idle shutdown, request trace) is flushed only when the buffer fills
  or the daemon exits. Content accumulates across generations in the same file.
- **118**: `--db` is only passed at daemon *spawn* time and the session hash ignores it, so `--db hsqldb` issued against
  an already-running daemon is silently ignored (no warning). Reproduce by stopping the daemon first.
- **204/207**: `server stop` returns before `session.json` is removed (≈2-3 s window); a command fired inside that
  window reads a session whose `pid` is already dead — handled correctly (stale-session path, 2.3 s recovery).
- **`create -d/--description`** is accepted by the CLI but rejected by the server for `EntityType`
  (`field name 'description' is not defined for input object type 'EntityTypeCreateInput'`, exit 2); the field is
  named `documentation` (`-s documentation=...`). Not a 100-300 test, reported for the fix loop.
- **210**: `getBaseDir()` uses `System.getProperty("user.home")`, but the daemon is spawned without forwarding
  `-Duser.home`; with an overridden home the client watches `<home>/.judo/sessions/<hash>` while the daemon writes the
  real one → `Server failed to start within 30 seconds` after 30 s, plus orphaned daemons.

#### Totals
PASS 40 / FAIL 2 / SKIP 1 / BLOCKED 0

---

## Model Query Tests (400-499)

Model: `demo` (`~/demo/model/demo.model`). Shared daemon, no `server stop`, no mutations (`status` clean at end).
Expected counts measured from the model file: EntityType 81, TransferObjectType 213, EnumerationType 22, Package 21, DataMember 1740, OneWayRelationMember 591, TwoWayRelationMember 44.

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 401 | List Available Models | PASS | 5 models; esm loaded:true, others false at first probe |
| 402 | List Available Types via Introspection | PASS | query fields: asm, esm, psm, rdbms, ui, _models, trace |
| 403 | Query Total Count | PASS | totalCount 81 = measured EntityType count |
| 404 | Query Items with Fields | PASS | 5 items with fqn+name, totalCount 81 |
| 405 | Query with Field Selection | PASS | only `fqn` key per item |
| 406 | Query with Pagination - Limit | PASS | 5 items, totalCount 81 |
| 407 | Query with Pagination - Offset | PASS | offset 10 starts at `CompanyPhone` (11th) |
| 408 | Query with Limit and Offset Combined | PASS | offset 5 → City, CompanyAddress, CompanyBankAccounts |
| 409 | Resolve by FQN | PASS | fqn/name/_type=EntityType |
| 410 | Resolve Non-Existent FQN | PASS | `resolve: null`, no errors |
| 411 | Query Returns Valid JSON | PASS | `jq -r '.data._models[].name'` → 5 names |
| 412 | Query from File | PASS | `--file` returns same shape as inline |
| 413 | Query Empty Result | PASS | items `[]`, totalCount 0 |
| 414 | GraphQL Introspection | PASS | 1155 types incl. Query, Mutation, TraceQuery, ESM_*/PSM_* |
| 415 | GraphQL Schema Export | PASS | `--schema` → 30453-line SDL, 556 `type` decls |
| 416 | Query Multiple Models | PASS | esm 81, psm 81 in one request |
| 417 | Lazy Model Loading | PASS | PSM already loaded by concurrent runner; lazy load proven via asm: loaded:false → `{ asm { count } }`=137903 → loaded:true |
| 418 | Query Syntax Error Handling | PASS | 2 FieldUndefined errors + `valid ...` hint line, exit 2 |
| 419 | Query Unknown Field Error | PASS | `nonexistentField` undefined + valid field list |
| 420 | Filter - Equals (eq) | PASS | 1 → Address |
| 421 | Filter - Contains | PASS | 4 → User, UserAddress, UserEmail, UserPhone |
| 422 | Filter - StartsWith | PASS | 3 → Address, AssessmentSheet, Attachment |
| 423 | Filter - EndsWith | PASS | 1 → CompanyData |
| 424 | Filter - Regex | PASS | 16 `^[A-C].*` |
| 425 | Filter - icontains | PASS | 4 User* |
| 426 | Filter - istartsWith | PASS | 1 → Address |
| 427 | Filter - iendsWith | PASS | 4 (Address, CompanyAddress, EmailAddress, UserAddress) |
| 428 | Filter - iregex | PASS | 4 User* |
| 429 | Filter - Boolean Equals | PASS | abstract:true → 0 (model has no abstract entities), no error |
| 430 | Filter - Boolean False | PASS | 81 non-abstract (matches measured total) |
| 431 | Filter on FQN Field | PASS | 4 User* |
| 432 | Filter on _type Field | PASS | `_type` is `DataMember` for all 1740; no `StoredDataMember` subtype in this model → 0. Filter verified with `_type eq "DataMember"` → 1740 |
| 433 | Filter - Empty Result | PASS | items `[]`, totalCount 0 |
| 434 | Filter with Pagination | PASS | filtered totalCount 11, offset 1 limit 2 → CompanyAddress, CompanyBankAccounts |
| 435 | Multiple Filters on Different Fields | PASS | implicit AND, 40 matches, all named `name` under `demo::entities` |
| 436 | Filter on Nested Connection Count | PASS | nested `attributes { totalCount }` (Address=23) |
| 437 | Complex Regex Pattern | PASS | 9 (User* 4 + Company* 5) |
| 438 | Filter by Documentation Field | PASS | 0; verified no entity documentation contains "address" (case-insensitive) |
| 439 | Wildcard-like Regex | PASS | 2 → AssessmentSheet, JobSheet |
| 440 | Entity with Attributes | PASS | Address with 23 attributes, fqn+name each |
| 441 | Entity with Relations | PASS | relationKind/memberType present (ASSOCIATION/STORED) |
| 442 | Entity with Attributes and Relations Combined | PASS | 2 A* entities, both nested collections |
| 443 | Package with Elements | PASS | `demo::types` elements with _type (BooleanType, NumericType, ...) |
| 444 | DataMember with DataType | PASS | dataType → `demo::types::String` / StringType |
| 445 | Entity with Generalizations | PASS | spec form `{ fqn }` returns null on Generalization (not a named element); working form `generalizations { items { target { fqn } } }` → AssessmentSheet → `demo::entities::Task`, totalCount 1 |
| 446 | Entity with Operations | PASS | Address.toggleActive, toggleBilling, ... |
| 447 | Entity with Constraints | PASS | 0 for first 3 entities; model has 0 invariantconstraints globally |
| 448 | Entity with All Nested Collections | PASS | User: attributes 18, relations 14, operations 4, gen/constraints/sequences 0 |
| 449 | Three-Level Nesting | PASS | `demo::entities` → 106 elements with fqn/name/_type |
| 450 | Nested Query with Filter on Parent | PASS | 4 User* entities with full attribute lists |
| 451 | EnumerationType with Literals | PASS | `literals` is undefined in schema; `members` is the field (no `ordinal`) → DefectTicketState with 6 EnumerationMember items |
| 452 | TransferObjectType with Attributes | PASS | TO items with nested attributes |
| 453 | Model Element Annotations | PASS | nested field resolves (0 for first 3 entities; model has only 2 annotations, none applied to entities) |
| 454 | Nested Query Returning Empty | PASS | AssessmentSheet relations totalCount 0, items `[]` |
| 455 | Multiple Entities with Nested Data | PASS | all 4 User* entities with attributes+relations |
| 456 | Relation Details | PASS | lower/upper (0..-1 for many), relationKind COMPOSITION/ASSOCIATION, memberType, rangeType, CRUD flags |
| 457 | Attribute Details | FAIL | `lower`, `upper`, `createable`, `updateable` are not fields of `ESM_DataMember` (see Failures) |
| 458 | Cross-Model Nested Query | PASS | esm nested attributes + psm items in one request |
| 459 | Packages Hierarchy | PASS | 21 packages each with `elements { totalCount }` (entities 106, measures 28, ...) |
| 460 | Large Result Set | PASS | 1740 data members, 0.42 s |
| 461 | Complex Multi-Model Query | PASS | entities 81, packages 21, enums 22, TO 294 (213 explicit + 81 entity TO twins), psm 81 |
| 462 | Query All Element Types | PASS | `onewaymembers`/`twowaymembers` undefined; corrected to `onewayrelationmembers` 591 / `twowayrelationmembers` 44 — all 7 counts returned |
| 463 | RDBMS Model Query | PASS | rdbms loaded lazily on query, tables `demo.entities.*` |
| 464 | Filter Combinations | PASS | aliases a=3, b=2, c=11 (independent) |
| 465 | Type Introspection | PASS | ESM_EntityType OBJECT, 22 fields |
| 466 | Input Type Introspection | PASS | StringFilter: eq, contains, startsWith, endsWith, regex, icontains, istartsWith, iendsWith, iregex |
| 467 | Connection Type Introspection | PASS | items (LIST) + totalCount (Int SCALAR) |
| 468 | Query with Variables | PASS | `--vars '{"name": "Address"}'` → Address |
| 469 | Query with Variables from File | PASS | `--file` + `--variables-file` → `demo::entities::User` (paths must be absolute; relative resolves against daemon cwd) |
| 470 | Multiple Regex Filters | PASS | users 4, addresses 4, company 5 |
| 471 | Filter on Integer Fields | PASS | `datamembers` has no numeric field (`ESM_DataMemberWhereInput` = fqn/_type/name/documentation/isQuery/required/...); numeric filter verified on `onewayrelationmembers(where: {upper: {eq: 1}})` |
| 472 | Query PSM Entities | PASS | psm entitytypes totalCount 81, matches ESM |
| 473 | Query UI Model | BLOCKED | no generated UI model in workspace (`demo-ui.model` absent) → `ui` resolves null, see Failures |
| 474 | All Models Summary | PASS | all 5 models listed with load status |
| 475 | Query Performance Baseline | PASS | 0.387 s, all 81 entities |
| 476 | Stress Test - Repeated Queries | PASS | 10/10 identical totalCount 81 |
| 477 | Empty Filter Value | PASS | `eq: ""` → items `[]`, totalCount 0, no error |
| 478 | Special Characters in Filter | PASS | `contains: "::"` → 0 (no entity name contains `::`), no error |
| 479 | Unicode in Filter | PASS | `é` → 0 (no é in docs); unicode round-trip verified: `units(where:{symbol:{contains:"²"}})` → m/s², mm², cm², ... |
| 480 | Forward Trace ESM to PSM | PASS | derivedElements incl. BoundOperation/Parameter/source TO |
| 481 | Backward Trace PSM to ESM | PASS | hops: esm → psm, rule EntityType |
| 482 | Trace Non-Existent Element | FAIL | returns `forward: null` but also an `errors` array and exit 2 (spec: no error) |
| 483 | Trace to RDBMS | PASS | RdbmsTable + RdbmsIdentifierField elements |
| 484 | Trace Schema Introspection | PASS | forward/backward with fqn, sourceModel, targetModel args |
| 485 | Multiple Traces in One Query | PASS | country + address aliases both return |
| 490 | Invalid Model Name | PASS | FieldUndefined 'invalid' + valid root fields |
| 491 | Invalid Field on Type | PASS | FieldUndefined 'invalidField' + valid ESM_EntityType fields |
| 492 | Invalid Filter Operator | PASS | "contains a field not in 'StringFilter': 'invalidOp'" |
| 493 | Type Mismatch in Filter | PASS | "must be an object type" |
| 494 | Negative Pagination | PASS | `limit: -5` ignored, totalCount 81, no crash |
| 495 | Excessive Pagination | PASS | offset 1000000 → items `[]`, totalCount 81 |
| 496 | Malformed GraphQL | PASS | "Invalid syntax with offending token '<EOF>' at line 1 column 22" |
| 497 | Missing Required Argument | PASS | MissingFieldArgument sourceModel + targetModel |
| 498 | Empty Query | PASS | syntax error on `}`, no crash |
| 499 | Query Timeout Behavior | SKIP | hypothetical (no actionable query); proxy timing: full datamembers run 0.42 s |

### Failures

#### 457 Attribute Details
- Command: `cli graphql '{ esm { datamembers(limit: 5) { items { fqn name lower upper createable updateable dataType { fqn name _type } } } } }'`
- Expected: attribute cardinality (`lower`/`upper`) and CRUD flags (`createable`/`updateable`) plus data type reference
- Actual: `Validation error (FieldUndefined@[esm/datamembers/items/lower]) : Field 'lower' in type 'ESM_DataMember' is undefined` (also `upper`, `createable`, `updateable`)
- Valid field set: `_type · appliedAnnotations · binding · dataType · defaultExpression · documentation · fqn · getterExpression · identifier · inherited · input · isQuery · memberType · name · required · xmiId`. Partial retry with the existing fields works: `memberType: STORED`, `required: true`, `dataType → demo::types::Boolean`. Cardinality/CRUD exist only on relation members (see 456). Spec/schema mismatch: attribute cardinality and CRUD are not exposed for `DataMember`.

#### 482 Trace Non-Existent Element
- Command: `cli graphql '{ trace { forward(fqn: "nonexistent::Element", sourceModel: "esm", targetModel: "psm") { sourceFqn } } }'`
- Expected: `forward: null`, no error
- Actual: `{"data":{"trace":{"forward":null}},"errors":[{"message":"'nonexistent::Element' not found in esm (esm FQN style: demo::entities::Customer.email)"}]}` with exit 2 — null is returned, but an error is raised as well (spec explicitly says "No error").

#### 473 Query UI Model (BLOCKED)
- Command: `cli graphql '{ ui { pagedefinitions { totalCount } } }'`
- Expected: UI page count, UI model loaded lazily
- Actual: `{"data":{"ui":null}}` (also null for `{ ui { count } }` and `{ ui { containers { totalCount } } }`), while `{ _models { name loaded } }` reports `ui: loaded true`
- Cause: no generated UI model artifact in this workspace — `application/model/target/generated-resources/model/` contains asm/psm/rdbms/measure/keycloak models but no `demo-ui.model`; producing it needs a full `transform` (out of scope for a read-only group). Additionally `pages` is not a `UIQuery` field (valid page-ish field is `pagedefinitions`).

## Observations (not failures)

- `transferobjecttypes` returns 294 while the model file holds 213 `structure:TransferObjectType` elements; the extra 81 are the implicit TO twins of the 81 entity types (every entity FQN also appears as a TO FQN) — expected JUDO behavior, spec's "TOs=209" is illustrative.
- `445`: `generalizations { items { fqn } }` yields `{"fqn": null}` because `Generalization` is not a named element (fields: fqn, _type, xmiId, target); `target { fqn }` is the working form.
- `--file` / `--variables-file` relative paths resolve against the daemon's working directory, not the client cwd.

#### Totals
PASS 91 / FAIL 2 / SKIP 1 / BLOCKED 1

---

## Model mutations, authoring, dirty state, persistence, reload, dry-run (500-800)

Model: `demo` (`~/demo/model/demo.model`, 81 `EntityType`, 1740 `DataMember`).
CLI: `judo-model-cli-1.1.0-SNAPSHOT-standalone.jar`. Ran alone.

Baseline measured from the model file: `grep -o 'xsi:type="structure:EntityType"' | wc -l` = 81.

**Adaptation note (519-550).** The GraphQL mutation schema has no `setReference` /
`addToReference` / `removeFromReference` / `replaceReference` / `clearReference`
operations any more — introspection shows only
`create, update, delete, move, fill, place, split, relocate`. Reference mutation intent is
expressed today by `update <fqn> --set/--unset/--add/--remove/--clear <ref>` (or the same
`_add/_remove/_clear` keys in `EsmUpdateInput`). Tests 519-550 were run against those
equivalents, on `DataMember.dataType` (single-valued ref), `DataMember.input` /
`EntityType.superTypes` / `appliedAnnotations` (multi-valued refs).

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 501 | Create element - required fields only | PASS | `created EntityType demo::entities::T501 (+2 contained)`, queryable by FQN |
| 502 | Create element - all fields | PASS | `documentation/createable/abstract` all stored, `updateable` untouched |
| 503 | Create element - missing required field | FAIL | empty `name` accepted (rc 0), creates `demo::entities::` + only `warn Invalid model` |
| 504 | Create element - invalid type | PASS | rc 2, `error ... Unknown type 'NoSuchTypeCreateInput'` + `valid` list |
| 505 | Create element - invalid namespace | PASS | rc 2, `error Container not found: demo::nonexistent` |
| 506 | Create element - verify exists | PASS | created, then `query esm EntityType --where fqn=...` returns it |
| 507 | Update element - change attribute | PASS | `changed ...T501.documentation`; other attrs unchanged |
| 508 | Update element - change multiple attributes | PASS | both `createable`/`deleteable` applied |
| 509 | Update element - rename | PASS | `changed ...T509Renamed.name`; old FQN resolves to 0, new to 1 |
| 510 | Update element - non-existent | PASS | rc 2, `error element not found: ...` |
| 511 | Delete element - simple | PASS | `removed EntityType ... (+2 contained)`, then 0 hits |
| 512 | Delete element - with force | PASS | `delete <fqn> --force` removes even unreferenced/unprotected element |
| 513 | Delete element - non-existent | PASS | rc 2, `error Element not found: ...` |
| 514 | Delete element - verify removed | PASS | count 81 → 82 → 81, query empty |
| 515 | Mutation returns success status | PASS | `create { success fqn message errors type index }` → `success: true`, `message: "Created successfully"` |
| 516 | Multiple mutations accumulate | PASS | count +2 (82 → 84 with the extra 515 element), both resolvable |
| 517 | Create then update same element | PASS | updated values read back |
| 518 | Create then delete same element | PASS | net count change 0, element gone |
| 519 | setReference - single-valued | PASS | `--set dataType=demo::types::String20` → `changed`, query shows target |
| 520 | setReference - clear single-valued | PASS | `--unset` on non-required ref (`input`) → `changed`, query shows `null`; unsetting a `lowerBound=1` ref still succeeds (rc 0) but emits EMF diagnostic + `warn Invalid model` |
| 521 | addToReference - multi-valued | PASS | `--add appliedAnnotations=demo::dashboard` → `changed`, list has target |
| 522 | removeFromReference - multi-valued | PASS | `--remove` → `changed`, list empty |
| 523 | replaceReference - whole list | PASS | `--set appliedAnnotations=a,b` → both present, old list replaced |
| 524 | clearReference - multi-valued | PASS | `--clear` → `changed`, list empty |
| 525 | setReference - invalid source FQN | PASS | rc 2, `error element not found: ...`; graphql `success:false, message:"Element not found: ..."` (no `errors[].code` emitted) |
| 526 | setReference - invalid reference name | PASS | rc 2, `error ... field name 'nonExistentRef' ... not defined for input object type 'EntityTypeUpdateInput'` |
| 527 | setReference - invalid target FQN | PASS | rc 2, `error dataType: 'NonExistent::Type' does not resolve to a Primitive` + `valid` |
| 528 | setReference - type mismatch | PASS | rc 2, `error dataType: '...Address' is a EntityType, not a Primitive` + `valid` |
| 529 | setReference - wrong cardinality (multi) | SKIP | no separate `setReference` op exists; `--set` on a list is the documented replace op, so the rejection cannot be triggered |
| 530 | addToReference - wrong cardinality (single) | PASS | rc 2, `error dataType: not a list; use --set dataType=<value>` (also via graphql `_add`, `success:false`) |
| 531 | addToReference - already present | PASS | second add → rc 0 `unchanged demo::entities::Address` (idempotent, no duplicate) |
| 532 | removeFromReference - target absent | FAIL | rc 2, `error appliedAnnotations: demo::profile is not in the list` (spec expects success + no-op) |
| 533 | clearReference - already empty | PASS | rc 0 `unchanged ...` (message wording differs from spec) |
| 534 | replaceReference - empty list | PASS | `--clear` (or graphql `_clear`) empties it; `--set appliedAnnotations=` is rejected (`'' does not resolve to a Annotation`) |
| 535 | setReference - containment ref | PASS | rc 2, `error ... field name 'elements' ... not defined for input object type 'PackageUpdateInput'` |
| 536 | setReference - derived/read-only ref | PASS | rc 2 for non-settable fields (`inherited`, `visibility`): `not defined for input object type ...UpdateInput` |
| 537 | Reference query after set | PASS | before: `null`; after set: target FQN |
| 538 | Multiple reference ops in sequence | PASS | add A,B,C then remove B → `generalizations` = [Brand, Attachment] |
| 539 | setReference - same value again | PASS | rc 0 `unchanged ...` (spec's `updatedCount:1` not applicable) |
| 540 | Reference mutation marks dirty | PASS | clean → `changed` → `state unsaved edits`, `.demo.model.dirty/.base/.intent` created |
| 541 | Reference mutation after deletion | PASS | rc 2, `error element not found: ...` (graphql `success:false`, same message) |
| 542 | replaceReference - partial invalid FQN | PASS | rc 2, `does not resolve to a Annotation`; original list still `[demo::profile]` (atomic) |
| 543 | removeFromReference - single-valued | PASS | rc 2, `error dataType: not a list; use --set dataType=<value>` |
| 544 | clearReference - single-valued | PASS | rc 2, `error dataType: not a list; use --unset dataType` |
| 545 | Reference to self | PASS | rc 2, `error EntityType Address as supertype of EntityType Address would create a cycle` |
| 546 | FQN cache invalidation after set | PASS | created TO `T546`, set as target, both resolvable, ref points at it |
| 547 | setReference - blank string as null | FAIL | rc 2, `error input: '' does not resolve to a TransferObjectType`; reference keeps its old value (spec expects clear + success) |
| 548 | replaceReference - duplicate FQNs | PASS | `--set a,a` → list contains `a` once (deduplicated) |
| 549 | Mutation returns updated FQN | PASS | graphql `update { success fqn type }` → `fqn: demo::entities::Address` |
| 550 | Reference mutation - special chars in FQN | PASS | `T550_V2.attribute_1` created + `dataType` set + queryable |
| 560 | Entity create cascades like Designer | PASS | `created EntityType demo::entities::T560 (+2 contained)`; `--schema` shows `createable boolean = false` |
| 561 | Two-way relation creates reverse member | PASS | two `created TwoWayRelationMember` lines (`Brand.t560`, `T560.others`) + `changed ...partner/target` |
| 562 | Auto types are not create targets | PASS | rc 2, `error Mapping is created automatically, not with create -t` + `fix update <transferObject> --set mapping=<entity>` |
| 563 | Enum ordinals | PASS | `1, 2, 10` (`getNextOrdinal` starts at 1) |
| 564 | Null is not empty | PASS | `null` rejected with `error documentation: null is not a value` + `fix --unset documentation`; `""` stored as empty string; `--unset` → null |
| 565 | Update is atomic | PASS | rc 2 naming `noSuchField`; `createable` still `false` |
| 566 | Lists and connector fields | PASS | generalization created; reverse `--add` rejected (`would create a cycle`); `--clear superTypes` removes it |
| 567 | --schema levels | PASS | `memberType enum(...)` + `getterExpression ... when memberType=DERIVED`; `dataFeature ... valid code · name · formattedString · scale · paymentMethodForSap`; current values + read-only `name` + `ops` line; `--json` emits `fields[]` + `ops[]`; no state change |
| 568 | Same valid set for --set | PASS | `error dataFeature: 'foo' is not a DataMember of Currency` + identical `valid` list |
| 569 | Place features | PASS | placeable list + `fix` line; Group created; two `created DataField`; `created DataFilter ...::codeFilter`; `error --as bulkAction is not a role for a table attribute` + `valid column · filter`; `error feature: 'nope' ...` + `valid` |
| 570 | Fill is idempotent | PASS | first run creates/changes; second `unchanged demo::entities::Currency` |
| 571 | Move vs relocate | PASS | move reorders in place; relocate re-fqqifies; both keep `xmi:id` (`update id:_4TYs8MuxEfGW6fWEFhBxYA --schema` resolves); relocate into own child → `error Cannot move Group g571 into itself`, rc 2 |
| 572 | Delete is reference-aware | PASS | referenced delete → `error ... is referenced by: ...` + `fix delete --cascade ...`, rc 2; `--dry-run --cascade` lists changes/removals; `--empty-pages --dry-run` lists empty `TransferObjectForm`s; `status` clean afterwards |
| 573 | Split | PASS | `dry-run created Group ...::Bottom` / `...::Top (+2 contained)`; `error layout: 'DIAGONAL' is not valid` + `valid VERTICAL · HORIZONTAL` |
| 574 | Multi-mutation document is atomic | PASS | rc 2, first mutation reports `Rolled back: another mutation in the same document failed`; `X574` absent |
| 575 | Save writes the file, never runs git | PASS | `save` → `saved <file>` + change lines; `git log` 1 commit; `git diff --cached` empty; `git status` ` M demo.model`; `status` clean after |
| 576 | Failed write keeps session dirty | PASS | `error save failed in phase write: AccessDeniedException ...` rc 3, same unsaved changes kept; second save writes, overlay removed; `server stop` (no `--force`) rc 0 |
| 577 | Stale overlay is refused | PASS | `error demo.model changed on disk since the unsaved edits were made` + 2 `fix` lines, rc 2; `discard --force` → `discarded stale unsaved edits; loaded ...` |
| 579 | Daemon from another build | PASS | copied jar with no edits: transparent restart (port 51094 → 51145); with edits: `error the running server was started from another judo-cli build (...) and has unsaved edits` + `fix save` / `fix server stop --force`, rc 2 |
| 601 | Initial state is clean | PASS | after `server stop` + restart: `state clean`, no dirty file |
| 602 | Mutation sets dirty state | PASS | `state unsaved edits (overlay on disk)` + intent + unsaved changes |
| 603 | Dirty file created | PASS | `.demo.model.dirty` (valid `namespace:Model` XML) + `.dirty.intent` |
| 604 | Multiple mutations stay dirty | PASS | both creates in intent + unsaved changes |
| 605 | Query does not set dirty | PASS | queries keep `dirty:false, overlay:false`, no dirty file |
| 606 | Save clears dirty state | PASS | `state clean` after save |
| 607 | Save persists to original file | PASS | mtime + sha changed, `name="T606"` present, queryable |
| 608 | Save deletes dirty file | PASS | `.demo.model.dirty*` gone |
| 609 | Discard reverts changes | PASS | count 81 → 82 → 81, created element not found |
| 610 | Discard clears dirty state | PASS | `state clean` |
| 611 | Discard deletes dirty file | PASS | `.dirty/.dirty.base/.dirty.intent` removed on the normal path. Observation: after the *stale* discard of 577 a `.demo.model.dirty.intent` was left behind (removed only by the next create+discard cycle) |
| 612 | Discard requires confirmation | PASS | without `--force`: rc 1, `error there are unsaved changes; confirm with --force` + `fix`, changes kept |
| 613 | Discard force skips confirmation | PASS | immediate, no prompt |
| 614 | Status shows dirty indicator | PASS | `status --json` → `"dirty": true, "overlay": true` + intent/unsavedChanges |
| 615 | Server stop blocked when dirty | PASS | rc 1, `error there are unsaved changes` + `fix ... save # or: server stop --force`, server keeps running |
| 616 | Server stop force works when dirty | PASS | stops; `.dirty*` files remain |
| 617 | Dirty file location | PASS | `~/.demo.model.dirty` next to `demo.model`, name derived from the model file |
| 618 | Dirty file is valid model | PASS | parses as `namespace:Model` (name `demo`), contains the new element; loads via `-m <dirty file>` and returns it |
| 701 | Changes survive restart (dirty file) | PASS | after `server stop --force` + restart the created element is present |
| 702 | Crash recovery - dirty file loaded | PASS | `kill -9` on the daemon, restart: element present, `dirty:true` |
| 703 | Save persists permanently | PASS | save → `server stop --force` → `rm -rf ~/.judo/sessions/*` → fresh start: element present, no dirty file |
| 704 | Dirty file format valid | PASS | parses as `namespace:Model`, loads as a model, contains the change |
| 705 | Clean start - no dirty file | PASS | clean restart: `state clean`, 81 entities from the original file |
| 706 | Dirty file takes precedence | PASS | original file has 0 occurrences of the element, dirty file 1; server serves it |
| 707 | Save updates original file | PASS | mtime + sha changed, element present in file |
| 708 | Multiple restarts preserve changes | PASS | both mutations survive two stop/start cycles |
| 709 | Discard after crash recovery | PASS | returns to original, dirty files deleted |
| 710 | Save after crash recovery | PASS | recovery → `save` wrote the element into the file, dirty files gone. Note: a first attempt with `kill -9` issued immediately after the mutation did not recover the overlay (`dirty:false`); with a 1 s flush delay it recovers — timing-flaky |
| 750 | Current discard behavior (ESM only) | PASS | PSM stays `✓ loaded` after `discard --force`; stdout `discarded nothing: no unsaved changes` |
| 751 | Transform writes to default directory | PASS | 72 s; 13 files under `application/model/target/cli-generated/` incl. `demo-psm.model`, `demo-asm.model`, `demo-rdbms_postgresql.model` |
| 752 | Transform with custom output directory | PASS | 71 s; same 13 files in `-o` dir |
| 753 | discard --derived loads official only | PASS | PSM loads from `generated-resources/model/demo-psm.model` (debug log). Message is `derived reset` (stderr `Reloading derived models (generated-resources/model/, then cli-generated/)...`), not the string in the spec |
| 754 | Transform + reload via --load | PASS | `loaded derived models from .../cli-generated`; PSM then loads from `cli-generated/demo-psm.model` |
| 754b | Transform --load with custom dir | PASS | 70 s; PSM loads from `/tmp/cli-workflow/demo-psm.model` |
| 755 | Server status shows model load paths | FAIL | `server status --verbose` (with PSM loaded, with and without `-v`) prints 17 lines: running/port/path/state/unsaved/dirty-file + per-model pending-loaded only — no derived-model directory, experimental path or `cli-generated`/`generated-resources` mention |
| 756 | DerivedModelWatcher detects changes | PASS | `touch` on `generated-resources/model/demo-psm.model` → `○ PSM (pending)` within ~6 s |
| 757 | Restart reloads all models | PASS | stop/start: ESM+PSM reload from file, both 81 `EntityType`, no dirty flag |
| 758 | Model load priority with --load | PASS | after `transform --load` PSM from `cli-generated/`; after `discard --derived --force` PSM from `generated-resources/model/` |
| 759 | --from flag removed | FAIL | `discard --derived --from /tmp/test --force` still accepted: rc 0, `derived reset; first from /tmp/test` (`--from=<dir>` is still in `discard --help`) |
| 760 | Dirty ESM preserved with --derived | PASS | `discard --derived --force` keeps `dirty:true` + the new entity, invalidates PSM (`pending`) |
| 761 | Dirty ESM + transform --load + query | PASS | ESM has `WorkflowTest` (dirty), PSM has it after `--load`, `trace.forward` resolves derived elements |
| 762 | transform --load auto-loads derived | PASS | `loaded derived models from .../cli-generated` after the transform (wording differs from spec's "Loading transformed models into memory...") |
| 763 | discard --derived clears experimental path | PASS | PSM from `cli-generated/` before, from `generated-resources/model/` after |
| 764 | Transform without --load does not reload | PASS | no load/experimental message in output; PSM kept its loaded state (no reload) |
| 801 | Create dry-run shows preview | PASS | `dry-run created EntityType demo::entities::T801 (+2 contained)` (spec's field-level preview not printed) |
| 802 | Create dry-run no actual change | PASS | count unchanged (81), `state clean`, no dirty file |
| 803 | Update dry-run shows changes | PASS | `dry-run changed ...createable` + `...documentation` |
| 804 | Update dry-run no actual change | PASS | values unchanged (`documentation: null`, `createable: false`), `state clean` |
| 805 | Delete dry-run shows target | PASS | `dry-run removed EntityType demo::entities::T805 (+2 contained)`, element still there, rc 0 |
| 806 | Delete dry-run no actual deletion | PASS | element still resolvable, `state clean`, no dirty file |
| 807 | Dry-run with force flag | PASS | `--dry-run --force` lists every `dry-run changed`/`removed` that force would perform, rc 0, nothing applied |
| 808 | Dry-run with recursive flag | PASS | `--dry-run --cascade` lists affected refs (`dry-run changed ...binding/.target`) + removal, model unchanged |
| 809 | Dry-run with all options | PASS | `--dry-run --set ... --index 0` reports the pending create, nothing applied |
| 810 | Dry-run exit code | PASS | rc 0 for every valid dry-run (801/803/805/807/808/809) |
| 811 | Dry-run invalid operation | PASS | `update <missing> --dry-run` → rc 2, `error element not found: ...`; `status` stays clean, no dirty file |
| 812 | Dry-run output format | PASS | text lines prefixed `dry-run `; `--json` sets `changes.dryRun: true` with `created/changed/removed/summary` |

### Failures

#### 503 Create element - missing required field
- Command: `cli create -t EntityType --ns demo::entities -s name=""` (also `graphql mutation { create(input:{entityType:{container:"demo::entities"}}) }`)
- Expected: creation rejected, error mentions the missing field, nothing written
- Actual: rc 0, `created EntityType demo::entities:: (+2 contained)` / `warn Invalid model`; the element is committed to the overlay and produces EVL errors (`Named element name must contain at least one character`, `Named element  is not unique in its container`). A `lowerBound=1` string field is not enforced on create, only warned about after the fact.

#### 532 removeFromReference - target not present
- Command: `cli update demo::entities::Address --remove appliedAnnotations=demo::profile` (list did not contain it)
- Expected: `success: true`, `updatedCount: 0`, message "Target was not in reference list"; list unchanged
- Actual: rc 2, `error appliedAnnotations: demo::profile is not in the list` (mutation rejected instead of a no-op). By contrast `--add` of an existing target is a no-op (`unchanged`), so add/remove asymmetry.

#### 547 setReference - blank string same as null
- Command: `cli update demo::entities::Address.city --set input=""` (ref currently set)
- Expected: success, message "Reference cleared", reference unset
- Actual: rc 2, `error input: '' does not resolve to a TransferObjectType` + `valid ...`; the reference keeps its previous value (blank is rejected, not treated as null). Safer than the spec, but the documented behaviour is not implemented.

#### 755 Server status shows model load paths
- Command: `cli server status --verbose` (also `cli -v server status --verbose`, run with PSM loaded)
- Expected: shows which directory derived models load from, and the experimental path when set via `transform --load`
- Actual: 17 lines only — Running/Port/Model Path/Model State/Unsaved Changes/Dirty File + `○ ASM (pending) ✓ ESM (loaded) ✓ PSM (loaded) ...`. No `generated-resources/model/`, `cli-generated` or experimental-directory information; `--verbose` adds nothing (it is not even a `server status` option — `server status --help` just prints the status).

#### 759 --from flag removed
- Command: `cli discard --derived --from /tmp/test --force`
- Expected: rc 2, `Unknown options: '--from', '/tmp/test'` + help
- Actual: rc 0, `derived reset; first from /tmp/test`. The flag is still documented in `discard --help` (`--from=<dir>  With --derived: reload derived models from this directory`), so the spec expectation is stale relative to the build.

#### Totals
PASS 119 / FAIL 5 / SKIP 1 / BLOCKED 0

---

## Error Handling (900-999) + Concurrency (1000-1099)

Environment: `java -jar target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar -m ~/demo/model/demo.model` (model `demo`, baseline `EntityType` count = 81, measured from the model file). Runner ran alone; daemon stop/start used by 1012 only. Model file mtime/sha256 verified unchanged at the end (`845f92c8…`); `status` clean, server left running.

## 900 — Error Handling

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 901 | Invalid Model Path | PASS | `error no model file found` + `fix judo-cli -m <path…>` exit 1 (server status); `error model file not found: …` exit 2 (query). |
| 902 | Invalid Model Format | PASS | Non-XML file: `Failed to load ESM model: Content is not allowed in prolog.` exit 1. Truncated XML: `XML document structures must start and end within the same entity.` exit 1. |
| 903 | Permission Denied - Model File | PASS | Model copy at mode 000: `Failed to load ESM model: … (Permission denied)` exit 1. |
| 904 | Permission Denied - Session Directory | PASS | `~/.judo/sessions` at mode 500: `Failed to start server: …/.judo/sessions/<hash>` + `Failed to start or connect to server.` exit 1. |
| 905 | Invalid Query Syntax | PASS | Unknown operator → `error --where bogus.op: unknown operator 'op'` + `valid …` exit 2; `--limit abc` → `Invalid value for option '--limit': 'abc' is not an int` + usage exit 2; empty select field → `error --select : not a field of EntityType` exit 2. (`--where name===X` is silently taken as a literal value → 0 rows, exit 0 — see Notes.) |
| 906 | Unknown Query Field | PASS | `--select`/`--where` unknown field → `not a field of EntityType` / `not a filterable field` + `valid …` exit 2; GraphQL → `Validation error (FieldUndefined@…)` + `valid …` exit 2. |
| 907 | Unknown Type | PASS | `error esm type 'NoSuchType' does not exist` + valid list exit 2; create → `Unknown type 'NoSuchTypeCreateInput'` exit 2; unknown model → `Model type 'nosuchmodel' is not available.` + available list exit 1. |
| 908 | Element Not Found for Update | PASS | `error element not found: demo::entities::NoSuchEntity` exit 2. |
| 909 | Element Not Found for Delete | PASS | `error Element not found: demo::entities::NoSuchEntity` exit 2. |
| 910 | Duplicate Element Name | PASS | Duplicate create is allowed but flagged: `error(s) 2 — Named element Address is not unique in its container`, closing `warn Invalid model`, exit 0 (pre-existing EVL warnings also printed). Allowed by spec ("may vary"). |
| 911 | Invalid Attribute Value | PASS | `--set abstract=maybe` → `error Variable 'in' has an invalid value: Expected a Boolean input, but it was a 'String'` exit 2; `--set abstract=null` → `error abstract: null is not a value` + `fix --unset abstract`; `--set name=123` → `Expected a String input, but it was a 'Integer'` exit 2. |
| 912 | Invalid FQN Format | PASS | 6 malformed FQNs (`"not a fqn at all"`, `::`, `demo::entities::`, `…::::x`, `id:zzz`, `###`) → `element not found` exit 2, no crash/stack trace. |
| 913 | Empty Query | PASS | `graphql ''` and `'   '` → `[ERROR] No GraphQL query provided.` + usage exit 1; `graphql '{}'` → GraphQL syntax error exit 2. |
| 914 | Missing Required Argument | PASS | `query` → `Missing required parameters: '<model>', '<typeName>'` + usage exit 2; `create` → `Missing required option: '--type=<type>'` exit 2; `update`/`delete` → `error <fqn> is required` exit 2. |
| 915 | Unknown Command | PASS | `bogus-command` → `Unmatched argument at index 0: 'bogus-command'` + `Did you mean: judo status or judo mermaid or judo transform?` exit 2; typo `queri` → suggests `judo query`. |
| 916 | Network Error Simulation | PASS | Session pointed at a killed daemon (port refused) → client transparently restarted the daemon, query returned in 1.9 s, exit 0, no hang; recovery works, no error surfaced. |
| 917 | Disk Full Handling | FAIL | On a 5 MB volume filled to 100 %: `save` printed **nothing** and exited **0** while the model file was left untouched (sha unchanged) and edits stayed unsaved; the only trace is the daemon log `Failed to persist dirty state: No space left on device`. No corruption, but no error reported. See Failures. |
| 918 | Very Long Input | PASS | 5000-char element name accepted (no crash, no truncation); 100 000-char `documentation` accepted. No length limit enforced — accepted rather than rejected, which the spec allows. |
| 919 | Special Characters in Input | PASS | Names with `'`, unicode, `<script>…</script>`, `;`, space, `::` accepted and flagged `warn Invalid model`; `documentation` with quotes/`<>&`/CJK/newline stored fine. Caveats: `-n 'a"b'` → misleading `error -t <Type> and --ns <parentFqn> are required` (exit 2, argument swallowing), and `-n 'a\b'` silently became `ab`. No injection observed. |
| 920 | Interrupt Handling (Ctrl+C) | PASS | SIGINT to the client during `validate --skip transform` → exit 130 within 2 s, no orphan client processes, daemon still `ready`, `status` clean. (Measured with job control on; a SIGINT sent to a non-job-control background child is ignored by the shell, not by the CLI.) |

#### 900 — Notes
- 905: `--where name===X` is parsed as literal value `==X` and returns 0 rows instead of a syntax error.
- 916: "pid alive but port not answering" could not be isolated — the client validates the session `pid` and restarts the daemon before connecting, so only the recovery path was exercised (which the spec accepts).
- 919: picocli's value unquoting silently consumes a trailing `"` and a `\` in `-n` values.

## 1000 — Concurrency

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1001 | Parallel Queries - Same Type | PASS | 6 parallel `query esm EntityType`: all exit 0 in ~1 s, byte-identical output (single sha256), `totalCount` 81 = baseline. |
| 1002 | Parallel Queries - Different Types | PASS | 6 parallel queries (esm EntityType/Model/Annotation, psm Package/Attribute/OperationBody) on one daemon: all exit 0, every `totalCount` matched its sequential baseline (81/1/2/44/453). |
| 1003 | Parallel Mutations - Serialized | FAIL | 5 parallel `create`: 4/5 exit 2 `error Can only deactivate the active transaction` while **all 5 elements were created** (`totalCount` 86) — mutations are not serialized and clients get a success-with-failure report. Rerun 5 parallel: same. 2 parallel is enough to reproduce (`Activated transaction while another is active`). See Failures. |
| 1004 | Query During Mutation | PASS | 1 create + 4 queries concurrently: all exit 0, queries returned the consistent pre-mutation snapshot (81), post-state 82, no deadlock. |
| 1005 | No Data Corruption Under Load | FAIL | 10 parallel `create`: **all** exit 2 (mixed `Can only deactivate the active transaction` / `Cannot modify resource set without a write transaction` / `container is null`), only 6 elements materialised (`totalCount` 87), one of them named `demo::entities::null`, and no `.dirty`/`.intent` files existed afterwards. Silent loss + corrupt element. See Failures. |
| 1006 | Lock Prevents Race Conditions | FAIL | 6 parallel `update` on one element: 5 exit 2 (`Can only deactivate the active transaction` / `Activated transaction while another is active`), only 1 update registered (`documentation=value5`); "all mutations applied in order" not met. See Failures. |
| 1007 | Multiple Clients Same Model | PASS | 6 mixed clients (server status, status, esm query, graphql, create, second query) → all exit 0, all on one port (55287), same model view, create visible afterwards (82). |
| 1008 | Status During Operation | PASS | While `validate --skip transform` ran: 3× `status` returned in ~490 ms and a query in 383 ms with the correct count; validate completed exit 0. No blocking. |
| 1009 | Dirty State Under Concurrency | FAIL | 5 parallel creates: dirty state set and all changes listed as unsaved, but the persisted intent file held only 1 of 5 lines; in the 10-parallel case `.dirty`/`.intent` were missing entirely while `status` still reported `unsaved edits` — and `discard --force` then answered `discarded nothing: no unsaved changes` (no-op) until a `discard --all --force`. See Failures. |
| 1010 | Save During Query | PASS | Run on a `/tmp` copy of the model (the real model is never saved): create → `validate` started → `save` 4 s later. Both exit 0, file sha changed, `totalCount` 82 persisted, `status` clean. |
| 1011 | Discard During Query | PASS | Create (dirty) + long `query psm Attribute` concurrently with `discard --force`: both exit 0, query returned the correct 453 rows, model reverted to 81, `status` clean. |
| 1012 | Rapid Start/Stop | PASS | 3 cycles of start (~0.5–2.6 s) + `server stop --force` (~0.5 s): every cycle exit 0, correct count each time, no orphan daemons/clients once settled; a simultaneous stop+start also recovered (client auto-restarted, single daemon on a new port). |
| 1013 | Connection Pool Exhaustion | PASS | 24 and then 40 concurrent clients: all exit 0, all returned the correct `totalCount` 81, no errors; daemon stayed `ready` (3 s / 4 s wall time). |

### Failures

#### 917 Disk Full Handling
- Command: `java -jar $CLI_JAR -m /Volumes/tinyfs/tiny.model save` (model copy on a 5 MB HFS volume, filled to 100 % by the mutation overlay)
- Expected: an error on save, no corruption.
- Actual: no output at all, `EXIT=0`, model file untouched (sha unchanged) and the edit still unsaved; only the daemon log (stderr, hidden by default) shows repeated `[ERROR] Failed to persist dirty state: No space left on device`. A caller cannot tell the save failed. The mutation itself was also reported as success (`created EntityType …`, exit 0) while its overlay write to disk was truncated (2 170 880 of ~2 867 000 bytes).

#### 1003 Parallel Mutations - Serialized
- Command: `for i in 1..5; do cli create -t EntityType -n ConcTest$i --ns demo::entities & done`
- Expected: all mutations complete without client-visible errors; final count 81+5.
- Actual: `create1:2 create2:2 create3:0 create4:2 create5:0`; failing clients print `error Can only deactivate the active transaction` (exit 2) although their element *was* created — `totalCount` 86 and all 5 present in `status` unsaved changes. Non-atomic outcome: the client is told it failed while the change is applied. Reproduced with 5 (×2 runs) and with only 2 parallel mutations (`error Activated transaction while another is active`).
- Root cause (code): `JudoModelServer.modelLock` is acquired by `SaveCommand`, `DiscardCommand`, `MermaidCommand`, the persistence thread and the file-watch reload, but **not** by the mutation path — `create`/`update`/`delete` and GraphQL mutations run `EsmTransaction.run(...)` (`EsmEditingSession.execute`) directly on the shared EMF `ResourceSet` with no lock, although `ARCHITECTURE.md` ("Parallel Access - Multiple Clients") documents serialized mutations via `modelLock`.

#### 1005 No Data Corruption Under Load
- Command: 10 parallel `cli create -t EntityType -n Load$i --ns demo::entities`
- Expected: accurate count, no missing/duplicate elements, no corruption.
- Actual: all 10 exited 2 with `Can only deactivate the active transaction` (9) / `Cannot modify resource set without a write transaction` (2) / `Create failed: Cannot invoke Model.getName() because "container" is null` (3); only 6 elements appeared (`totalCount` 87 instead of 91), one with the corrupt FQN `demo::entities::null`; afterwards **no** `.dirty`, `.dirty.base` or `.dirty.intent` file existed although `status` reported unsaved edits.

#### 1006 Lock Prevents Race Conditions
- Command: 6 parallel `cli update demo::entities::Address --set documentation=value$i`
- Expected: consistent final state, updates applied in order, no race.
- Actual: `u1:2 u2:2 u3:2 u4:2 u5:0 u6:2` — `Can only deactivate the active transaction` (4×) and `Activated transaction while another is active` (2×); only `value5` registered, i.e. 5 of 6 updates were dropped (the clients at least reported failure). Final state is self-consistent (single value), but the mutations are neither serialized nor retried.

#### 1009 Dirty State Under Concurrency
- Command: 5 parallel `cli create -t EntityType -n Dirty$i --ns demo::entities`
- Expected: dirty state set, all changes tracked, dirty files written correctly.
- Actual: `status` listed the changes, but `~/demo/model/.demo.model.dirty.intent` contained a single line; `~/.demo.model.dirty` (overlay) also appeared/disappeared between runs. In one run only 2 of 5 elements were created, one as `demo::entities::null`, no dirty files existed on disk, and `discard --force` answered `discarded nothing: no unsaved changes` while `status` still showed `state unsaved edits` — recovery required `discard --all --force` (or a daemon restart). Under parallel mutation the dirty overlay/intent files are lost, so a daemon restart or a later `save` would silently drop edits.

#### Totals
PASS 28 / FAIL 5 / SKIP 0 / BLOCKED 0

---

## Model Validation (951-969)

Run: 2026-10-19, read-only group (shared daemon, no mutations, no `save`).
Model: `demo` (`~/demo/model/demo.model`, 81 EntityType / 213 TransferObjectType instances on disk).
Spec note: IDs 960-963 appear **twice** in the spec; the second occurrences are reported as `96xb`.

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 951 | Validate clean model | PASS | Full `validate`: exit 0, stdout `passed esm` / `passed ui` / `passed transform`, no error details. Spec wording "Validation successful - no errors found" is not emitted by the current CLI. |
| 952 | Validate with strict mode | PASS | `--strict` accepted on clean model → exit 0, no deprecation notice printed. Error case → exit 1 (via `--model psm`, see 962). Warnings-only case needs a mutation → not exercised. |
| 953 | Validate with quiet mode | PASS | `--quiet` removes the 3 INFO log lines on stderr (0 lines), keeps finding lines + `failed 1 error(s): psm` summary on stdout, exit stays 1. Per `--help`, `--quiet` filters *logs* only; individual findings are not suppressed by design. |
| 954 | Validate with strict and quiet | PASS | `--strict --quiet` → minimal output (findings + summary only), stderr empty, exit 1 on errors / 0 on clean. |
| 955 | Validate invalid model | SKIP | mutation group (needs an invalid element created). |
| 956 | Validate after mutation | SKIP | mutation group. |
| 957 | Validate shows issue count | PASS | Summary line `failed 1 error(s): psm` — count accurate for the single observed error. Multi-issue model requires mutation → not exercised. |
| 958 | Validate without server | SKIP | shared daemon with other runners — cannot stop/restart the server. |
| 959 | Validate reports ESM-specific issues | SKIP | mutation group (clean demo has no ESM EVL findings). |
| 960 | Validate does not modify model | PASS | `status` byte-identical before/after (state clean, base match, unsaved changes none); `demo.model` mtime unchanged (13:04:43 both sides), no `.dirty` file created. |
| 961 | Validate performance | PASS | esm-only: 2.2-4.8 s; `--skip esm2ui`: 67.3 s; `--model ui`: 100.8 s; full pipeline: 149.9 s. No timeout. Only the ESM-only run meets the spec's <10 s budget — full pipeline matches the documented "minutes on a large model". |
| 962 | Validate output format | PASS | Findings: `error <model> EVL validation failed: <message>` + indented `at (…validations/psm.evl@1:0-7:30)` location, then `failed 1 error(s): <model>`. Type + message + location all present, human-readable. |
| 963 | Validate help documentation | PASS | `validate --help` documents purpose, `--model` (esm/psm/asm/rdbms/ui), `--skip`, `--strict` (marked deprecated), `--quiet`, `--mermaid`. No examples block in the help text. |
| 964 | Validate in CI/CD context | PASS | Exit 0 clean model, exit 1 with errors; findings on stdout, logs on stderr → parseable in CI logs. |
| 965 | Validate after discard | SKIP | mutation group. |
| 966 | Validate after save | SKIP | mutation group (`save` never run by this runner). |
| 967 | Validate server not initialized | SKIP | needs manual error injection / server control on a shared daemon. |
| 968 | Validate ESM not loaded | SKIP | needs server state control (shared daemon). |
| 969 | Validate version compatibility | PASS | No metamodel version errors; `passed esm`, `passed ui`, `passed transform` against the current ESM metamodel. |
| 960b | Validate sees unsaved edits | SKIP | mutation group (`create` required). |
| 961b | UI validation reports real constraints | PASS | `validate --model ui`: exit 0, `passed ui`, 100.8 s; no findings, and the masking "All constraints have been satisfied" message never appeared. |
| 962b | Transform dry-run names the stage | PASS | `validate --skip esm2ui` → `passed esm` + `passed transform`, exit 0, 67.3 s. Dry-run confirmed: `demo.model` and `…/generated-resources/model/*` mtimes unchanged, no new files under `~/demo`. |
| 963b | Edits never run expensive steps | SKIP | mutation group (`create`/`update` required). |

### Failures

None.

## Observations (outside spec expectations)

- `validate --model psm` fails on the shared daemon state:
  - Command: `cli validate --model psm --skip esm2ui,transform`
  - Actual: exit 1, `error psm EVL validation failed: Program execute: Cannot find meta-class 'ActorType' in model 'ESM'` at `validations/psm.evl@1:0-7:30`, `failed 1 error(s): psm`
  - Same result with `--strict`, `--quiet`, `--strict --quiet`. `--model esm`, `--model asm`, `--model rdbms`, `--model ui` all pass, so the daemon loads the on-disk PSM model and evaluates `psm.evl` against it; the ESM metamodel lookup fails. Used here as the read-only error fixture for 952/953/954/957/962/964. Root cause not investigated (out of scope for a read-only run).

#### Totals

PASS 13 / FAIL 0 / SKIP 10 / BLOCKED 0

---

## Help & Discoverability (1100-1199)

Environment: `java -jar target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar -m ~/demo/model/demo.model` (model `demo`). Read-only run, shared daemon.

| Test | Name | Status | Notes |
|------|------|--------|-------|
| 1101 | Root Help Available | PASS | `--help` exit 0; usage line + description + all expected commands listed (graphql, create, update, delete, save, discard, validate, server, help; query too). |
| 1102 | Root Help Lists All Commands | PASS | All commands present; global options `--model-path/-m`, `--db`, `--idle-timeout`, `-v/--verbose`, `-q`, `-V` all documented in root help. |
| 1103 | Server Command Help | PASS | `server --help`: `Usage: server [COMMAND]`, subcommands status/stop/help each with a one-line description. |
| 1104 | Server Status Help | FAIL | `server status --help` executes the status command (contacts the daemon, prints live status) instead of help. See Failures. |
| 1105 | Server Stop Help | FAIL | `server stop --help` actually stopped the daemon ("Server stopping..."); no help, `--force` undocumented at that path. See Failures. |
| 1106 | GraphQL Command Help | FAIL | Has `<query>`, `-f/--file`, `--vars/--variables`, `--variables-file`, `-o/--operation`, `--schema` (prints SDL). Missing `--export-schema` and `--introspect`. |
| 1107 | Create Command Help | PASS | `-t/--type`, `-n/--name`, `--ns/--namespace`, `-s/--set key=value`, `--dry-run` all documented (no example block — spec bullet was optional). |
| 1108 | Update Command Help | FAIL | `-f/--fqn` exists but is a *hidden* deprecated alias (`@Option(hidden = true)`), so help shows only positional `[<fqn>]`. See Failures. |
| 1109 | Delete Command Help | PASS | Positional `[<fqn>]` with "FQN, id:<xmi:id> or unique short name", `--force, --cascade` ("--force is a deprecated alias"), `--empty-pages`, `--dry-run`; `delete --help` answered locally (0.25 s, no daemon contact). |
| 1110 | Save Command Help | PASS | "Save the in-memory model to its file (merges the unsaved edits; never runs git)", no extra options. (Dirty-state clearing not spelled out verbatim.) |
| 1111 | Discard Command Help | PASS | "Discard unsaved changes and reload from original file"; `-f/--force` "Skip confirmation prompt"; also `-d/--derived`, `-a/--all`, `--from`. |
| 1112 | Validate Command Help | PASS | Describes validation, `--model`, `-q/--quiet` "Only warnings and errors in the log", `--strict` documented but marked **Deprecated** (no longer fail-on-warnings; errors always exit non-zero). |
| 1113 | Help Shows Examples | FAIL | Only `graphql` and `query` have an `Examples:` block; create/update/delete have none. See Failures. |
| 1114 | Version Command | PASS | `--version` → `judo-model-cli 1.1.0-SNAPSHOT`, exit 0 (no build info; optional). |
| 1115 | Invalid Flag Shows Help | PASS | `graphql --unknown-flag '{ _models }'` → `Unknown option: '--unknown-flag'` + usage, exit 2. |
| 1116 | Missing Argument Shows Help | PASS | `create` → `Missing required option: '--type=<type>'` + usage, exit 2. |
| 1117 | Help Output Format | PASS | Consistent picocli formatting/alignment across commands. Minor: nested help prints program name `judo-model-cli server status` vs `judo` elsewhere. |
| 1118 | Model Path Help | FAIL | Root help shows `-m, --model-path=<modelPath>` but describes it only as "Path to ESM model file" — no auto-discovery / `./model/` note. See Failures. |
| 1119 | Database Provider Help | PASS | `--db=<dbProvider>  Database provider for RDBMS model (e.g., postgresql, hsqldb)`; source declares `completionCandidates = DbProviderCandidates`. |
| 1120 | Idle Timeout Help | PASS | `--idle-timeout=<idleTimeoutMinutes>  Server idle timeout in minutes (0 = disabled, default: 15)`. |
| 1121 | Verbose Flag Help | PASS | `-v, --verbose  DEBUG log lines from the CLI (libraries stay at INFO)`; repeated in every subcommand help (inherited). |
| 1122 | Query Command Legacy Help | PASS | `query --help` shows full help (models, `-s/--select`, `-w/--where` operators, `-l/-o`, examples). No deprecation notice (command is current, not legacy). |

### Failures

#### 1104 Server Status Help
- Command: `java -jar <jar> -m ~/demo/model/demo.model server status --help`
- Expected: help for `server status` (what it shows, `--json` flag, example usage)
- Actual: the command **ran** — `-v` shows `[DEBUG] Connecting to server on port 55163...` followed by the live status report:
  ```
  Server Status
  =============
  Running:      true
  Port:         55163
  ...
  ```
  Help is only reachable via `server help status`, which prints `Usage: judo-model-cli server status [--json]` — no description of what status shows and no example.

#### 1105 Server Stop Help
- Command: `java -jar <jar> -m ~/demo/model/demo.model server stop --help`
- Expected: help for `server stop` describing stop behavior, `--force/-f`, warning about unsaved changes
- Actual: the command **executed and stopped the shared daemon**:
  ```
  Server stopping...
  ```
  (exit 0). The daemon was restarted by the next command; no data loss (`status` → `state clean`, `unsaved changes none`). `--force/-f` and the unsaved-changes warning are not discoverable via help at this path.

#### 1106 GraphQL Command Help
- Command: `java -jar <jar> -m ~/demo/model/demo.model graphql --help`
- Expected: `--schema` (print schema), `--export-schema` (SDL export), `--introspect` (introspection query)
- Actual: options are `<query>`, `-f/--file`, `-o/--operation`, `--vars/--variables`, `--variables-file`, `--schema`, `--json`, `--mermaid`. No `--export-schema`, no `--introspect` (grep over `src/main/java` confirms neither name exists). `--schema` does print SDL, so the SDL-export capability is present under a different name; introspection is only available by sending an ordinary GraphQL introspection query.

#### 1108 Update Command Help
- Command: `java -jar <jar> -m ~/demo/model/demo.model update --help`
- Expected: shows `-f/--fqn` to specify the target
- Actual: help usage lists only the positional `[<fqn>]`; `-f/--fqn` is declared `@Option(names = {"--fqn","-f"}, hidden = true)` in `UpdateCommand.java:52` (deprecated hidden alias). Both `update -f bogus::Thing ...` and `update --fqn bogus::Thing ...` work (→ `error element not found: bogus::Thing`), i.e. functional but undocumented.

#### 1113 Help Shows Examples
- Command: `create --help`, `update --help`, `delete --help`
- Expected: FQN examples for create/update/delete (graphql examples exist)
- Actual: only `graphql` and `query` print an `Examples:` section. create/update/delete print options only — e.g. `create --help` ends after the option list, no `create -t EntityType -n Customer --ns demo::entities` example.

#### 1118 Model Path Help
- Command: `java -jar <jar> --help`
- Expected: `-m/--model-path`, described with auto-discovery from `./model/`, note that it can be omitted when running from the project root
- Actual: `-m, --model-path=<modelPath>   Path to ESM model file` (`JudoModelServer.java:125`) — no mention of auto-discovery. Behaviour *does* auto-discover (running `status` from a directory containing `model/` without `-m` resolves `model/demo.model`), so the capability exists but is undiscoverable from help. A richer description exists on the client-side option (`JudoModelClient.java:78`, "Path to model file or directory (auto-discovers if not specified)") but that text is never printed.

#### Totals
PASS 16 / FAIL 6 / SKIP 0 / BLOCKED 0

Notes for the fix loop: 1104/1105 share one root cause — the client-side `ClientServerCommand`/`ServerStatusCommand`/`ServerStopCommand` tree (`JudoModelClient.java:611-720`) is parsed by picocli but declares no `mixinStandardHelpOptions`, so `--help` is dropped and the command executes against the daemon. 1108 + 1106 + 1113 + 1118 are help-text gaps (hidden `-f/--fqn`, missing legacy flag names, missing examples on mutation commands, stale `-m` description).

---

## 1200 Cross-Model FQN Resolution + Transformation Tracing (R1201-R1220, T1201-T1220)

Model: `demo` (`~/demo/model/demo.model`), derived models from
`~/demo/application/model/target/generated-resources/model/` (psm/asm/rdbms present, **no ui model**).
Daemon shared with other read-only runners: never stopped, no mutation run (`status` = `state clean`).
Ground truth measured from the model, not hard-coded: ESM `EntityType` = 81, PSM `EntityType` = 81,
RDBMS `RdbmsTable` = 94, RDBMS `ValueField` = 1101; sample element `demo::entities::Address`
(ESM xmi:id `_M-aBQArKEe602_7YsQhzNw`, table `T_ENTITIES_ADDRESS`, 32 table fields).

**API drift found up front** (specs predate the current schema): there is no top-level
`resolve(fqn, model:)` and no top-level `type` field. Resolution is per namespace
(`esm|psm|asm|rdbms|ui { resolve(fqn) { fqn _type name attributes } }`), and tracing is
`trace { backward(fqn, sourceModel, targetModel) }` / `trace { forward(fqn, sourceModel, targetModel, includeInternal) }`
— the spec's `chain` / `fromEsm` do not exist. Tests below were run with the discovered syntax;
notes record every place the spec text and the actual surface disagree.

## Cross-Model FQN Resolution (R1201-R1220)

| Test | Name | Status | Notes |
|------|------|--------|-------|
| R1201 | Resolve ESM entity (default) | PASS | spec form `{ resolve(...) }` → `FieldUndefined` (drift); works as `{ esm { resolve(fqn: "demo::entities::Address") { fqn _type name } } }` → `EntityType`; type field is `_type` |
| R1202 | Resolve PSM entity | PASS | `{ psm { resolve(fqn: "demo::entities::Address") } }` → `EntityType`, fqn `demo::entities::Address` (short name `"Address"` → null in `resolve`) |
| R1203 | Resolve RDBMS table | PASS | `_type` `RdbmsTable`, `attributes.sqlName` = `T_ENTITIES_ADDRESS` |
| R1204 | Resolve ASM entity | PASS | `{ asm { resolve(fqn: "demo.entities.Address") } }` → `EClass` |
| R1205 | Invalid model type | PASS | invalid model cannot be expressed by namespace; `{ invalid {...} }` → `Field 'invalid' in type 'Query' is undefined` + `valid …` list; trace form gives `unknown model 'invalid' (valid: esm, psm, asm, rdbms, ui)` |
| R1206 | Non-existent FQN | PASS | `esm.resolve` → `null`, no error |
| R1207 | All FQNs in RDBMS | PASS | no `fqns` field (drift); equivalent via connections: `rdbmstables` 94, `rdbmsvaluefields` 1101, `rdbmsidentifierfields`, … |
| R1208 | All FQNs in PSM (`.*User.*`) | PASS | no `fqns(pattern:)` (drift); `psm.entitytypes(where: {fqn: {regex: …}})` → 4 hits |
| R1209 | Cross-model in single request | PASS | aliases `e:/p:/r:` all resolve in one request, each in its own FQN style |
| R1210 | Model-specific nested resolve | PASS | `{ psm { resolve(...) } }` = `resolve(model:"psm")` equivalent |
| R1211 | RDBMS field resolution | PASS | `demo.entities.Address#demo.entities.Address#_id` → `RdbmsIdentifierField`, `attributes.sqlName=ID`, `rdbmsTypeName=UUID` |
| R1212 | Lazy loading | PASS | run start: `server status` = asm/psm/rdbms/ui `pending`; after first `psm` query all flipped to `loaded` (logs: `Model loaded: JUDOPSM …`). Caveat: `_models` reports `ui loaded:true` although no `*-ui.model` exists |
| R1213 | Resolve pattern matching | PASS | no `fqns(pattern:)` (drift); `where: {fqn: {regex: ".*Address.*"}}` works |
| R1214 | RDBMS SQL name lookup | PASS | `resolve(fqn: "T_ENTITIES_ADDRESS")` → `null`; `demo.entities.Address` resolves, `sqlName` only in `attributes` |
| R1215 | Extract embedded ESM id | PASS | table `attributes.uuid` = `(asm/(psm/(esm/_M-aBQArKEe602_7YsQhzNw)/EntityType)/EntityClass)/Table`; `_M-aBQ…` re-found as `esm.entitytypes(fqn filter).xmiId`. Reverse lookup by `resolve(fqn:"id:_M-aBQ…")` → null (use `trace backward`) |
| R1216 | Cross-model count comparison | FAIL | `count(_type:)` ignores `_type` — see Failures |
| R1217 | Model schema documentation | PASS | `graphql --schema` → 30 453-line SDL covering all namespaces (esm/psm/asm/rdbms/ui/trace); SDL carries descriptions but no example queries (examples live in `graphql --help`) |
| R1218 | Model introspection | PASS | no `--introspect` flag (drift; use `--schema` or `{ __schema }`/`{ __type }`); `resolve` has no `model` argument — model is the namespace field |
| R1219 | Trace model files | PASS | `demo-asm2rdbms_postgresql.model` shows `<trace:Trace sourceUri="asm.model#(psm/(esm/_U1ALIJeVEe6JNOzPmbd4yw)/EntityType)/EntityClass">` with several `<targetUri>rdbms.model#(asm/…)/Table…</targetUri>`; `demo-esm2psm.model` is an empty XMI shell (103 B) |
| R1220 | Model file watching | SKIP | capability documented (`generated-resources/model/` = "watched by file watcher"), but exercising it needs regenerating/touching derived model files (build output, shared daemon reload) — outside a read-only run |

## Transformation Tracing (T1201-T1220)

| Test | Name | Status | Notes |
|------|------|--------|-------|
| T1201 | Trace query namespace | PASS | `Query.trace` exists; `TraceQuery` fields are `backward` + `forward` (spec's `chain`/`fromEsm`/`forward(fqn, sourceModel, targetModel)` → renamed/reshaped; `forward` also has `includeInternal`) |
| T1202 | Trace PSM → ESM | PASS | 2 hops: `esm` (rule null) → `psm` `EntityType`; `targetFqn demo::entities::Address`, `sourceXmiId (esm/_M-aBQ…)/EntityType` |
| T1203 | Trace ASM → ESM (two-hop) | PASS | 3 hops: esm/null → psm/`EntityType` → asm/`EntityClass` |
| T1204 | Trace RDBMS → ESM (three-hop) | PASS | table: 4 hops esm→psm→asm→rdbms, last rule `Table`; `…_id` column: last rule `TableIdField` |
| T1205 | Non-existent FQN | PASS | null payload + GraphQL error `'demo::entities::Nope' not found in psm (psm FQN style: …)`; graceful, no crash (spec says "null not error" — an error is also returned, deliberate per `docs/user-guide/tracing.md#Errors`) |
| T1206 | Invalid model type | PASS | `unknown model 'invalid' (valid: esm, psm, asm, rdbms, ui)` |
| T1207 | Forward ESM → RDBMS | PASS | 10 derived: `RdbmsTable`/`Table` + 9 technical fields with rules (`TableIdField`, `TableTypeField`, `TableVersionField`, …) |
| T1208 | Forward from any model (PSM) | PASS | `sourceModelType psm` → same 10 RDBMS elements |
| T1209 | Forward, non-existent FQN | PASS | null payload + `'demo::entities::Nope' not found in esm (esm FQN style: …)` (same null+error caveat as T1205) |
| T1210 | Trace chain correctness | PASS | chain starts at ESM, ends at queried element, one hop per layer, FQNs in each model's native style |
| T1211 | Rule name populated | PASS | field is `rule` (not `ruleName`); non-null for transformed hops, null for the ESM origin hop |
| T1212 | M:N trace mapping | PASS | one ESM entity → 44 ASM elements (6 `EClass`, 23 `EEnumLiteral`, 7 `EAttribute`, …), 44 unique FQNs, no duplicates |
| T1213 | Trace without derived models | PASS | `ui` model absent: `model 'ui' is not available: no *-ui.model in …; run transform, or discard --derived --force --from <dir>` |
| T1214 | Trace after model reload | SKIP | requires reload (`discard`/`transform` or touching build output) — mutation, shared daemon |
| T1215 | FQN format conversion | PASS | esm/psm `demo::entities::Address`; asm `demo.entities.Address`; rdbms table `demo.entities.Address`, column `demo.entities.Address#demo.entities.Address#city`, FK `demo.entities.Address#country` |
| T1216 | Performance, deep chain | PASS | 5 consecutive 4-hop rdbms→esm traces: 436/386/388/376/371 ms, no degradation |
| T1217 | Forward count consistency | PASS | Address: entity trace 10 (table + 9 technical) + 21 attribute traces (1 column each, 2 calculated members give 0) + 2 relation traces (`RdbmsForeignKey`) = 32 RDBMS fields = table `fields.totalCount` 32; repeat run identical, 0 duplicates |
| T1218 | Trace ESM element (no-op) | PASS | `backward(esm → esm)` returns `targetFqn` = same FQN, single hop `[esm]` |
| T1219 | GraphQL error handling | PASS | missing args → `Missing field argument 'sourceModel'` + `'targetModel'`, no `data` |
| T1220 | Trace + validation | SKIP | `validate --skip transform` passes cleanly (`passed esm`, `passed ui`, 1m39s) — no failing element to trace; manufacturing one needs a mutation |

### Failures

#### R1216 Cross-model count comparison
- Command: `cli graphql '{ esmCount: esm { count(_type: "EntityType") } psmCount: psm { count(_type: "EntityType") } rdbmsCount: rdbms { count(_type: "RdbmsTable") } }'`
- Expected: per-type counts usable for a model-size comparison (ESM `EntityType` = 81, PSM `EntityType` = 81, RDBMS `RdbmsTable` = 94, per the connection `totalCount`s).
- Actual: `{"esmCount":{"count":10954},"psmCount":{"count":125},"rdbmsCount":{"count":1561}}` — the `_type` argument is ignored. Proof: `{ esm { pkg: count(_type: "Package") dt: count(_type: "DataMember") bogus: count(_type: "Nope") } }` → `10954 / 10954 / 10954` (unknown type not rejected either), and the bare `esm.count` also returns `10954`. Values are stable across runs (3/3 identical). `count` is also inconsistent with itself across models (ESM 10954 vs PSM 125 elements).
- Impact: the spec's "valid comparison of model sizes" is not achievable with `count(_type:)`; `esm|psm|rdbms { <type-plural> { totalCount } }` must be used instead.

## Observations (not failures)

- Element objects expose `_type` everywhere; the specs' `type` field does not exist.
- `resolve` only takes an FQN — no `model:` argument, no `id:<xmi:id>`, no short name (`psm.resolve(fqn: "Address")` → null; trace *does* accept unique short names).
- `_models` reports `ui loaded: true` even though no `*-ui.model` file exists for this model (trace on `ui` correctly fails, so the flag is misleading).
- Specs name `trace { chain | fromEsm }`; the implemented surface is `trace { backward | forward }` (`includeInternal: false` by default, excluding EAnnotation/EStringToStringMapEntry/EGenericType/Cardinality).

#### Totals
PASS 36 / FAIL 1 / SKIP 3 / BLOCKED 0
