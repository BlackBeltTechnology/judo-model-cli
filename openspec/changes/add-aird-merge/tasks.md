# Tasks

## 1. Dependencies

- [x] 1.1 Wait for the judo-meta-esm branch build containing `add-esm-aird-merge` on Nexus and pin `judo-meta-esm-version` to it in `pom.xml`; verify `mvn -U -q dependency:resolve` downloads it and `EsmRepresentationMerge` is in the jar
- [x] 1.2 Add the 5 `p2.osgi.bundle` dependencies (Sirius `model`, `diagram.model`, `tree.model`, `table.model` `7.4.10.202505160804`, GMF `notation` `1.10.0.202211151334`) next to `emf.compare`; verify `mvn -o -q package -DskipTests` succeeds and the standalone jar contains `org/eclipse/sirius/viewpoint/ViewpointPackage.class`
- [x] 1.3 Add northwind fixtures (`northwind-esm.model` + `representations.aird` from judo-meta-esm `northwind-model`) to `src/test/resources/aird/`; verify a test loads them through `EsmRepresentationMerge.diff` with no difference

## 2. AirdMerge core (TDD)

- [x] 2.1 Write failing `AirdMergeTest` for aird discovery (D2): found next to the model, explicit path wins, none or two candidates → error; then implement; verify the tests pass
- [x] 2.2 Write failing tests for the merge scenarios (clean layout merge, layout conflict keeps mine, `--take aird:<key>` resolves it, prefer theirs, dry run writes nothing, base/theirs/models unchanged, second run merges 0 and reports the same key); then implement `AirdMerge` over `EsmRepresentationMerge` with the temp mine model (D4) and `aird:` keys (D3); verify the tests pass
- [x] 2.3 Write failing tests for noise/generated/dangling rendering (`changeId` both sides no conflict, `refresh` line, `dangling` line, model cause on a node conflict); then implement the rendering; verify the tests pass

## 3. Command

- [x] 3.1 Add `--aird`, `--mine-aird`, `--theirs-aird`, `--base-aird` to `MergeCommand`, run `AirdMerge` after the model merge, print the `aird` section and combine exit codes (4 if either side has open conflicts); verify `MergeCommandTest` cases for text, JSON (`aird` object) and without `--aird` (no aird read)
- [x] 3.2 Absolutize `--mine-aird/--theirs-aird/--base-aird` in `JudoModelClient.absoluteDirArgs`; verify `ClientArgsTest`
- [x] 3.3 Run `mvn clean install`; verify all tests pass and the standalone jar is rebuilt

## 4. Docs and E2E

- [x] 4.1 Update `docs/commands/merge.md` (aird section, keys, write-at-merge-time note, exit codes, JSON) and copy it to `.pi/skills/judo-cli/docs/commands/`; add AGENTS.md rows for `AirdMerge` and `MergeCommand`; verify `kb_search "aird merge"` finds them
- [x] 4.2 Extend `prepare-demo-model.sh` to copy and anonymise the project's `.aird` (model hrefs renamed to `demo.model`) and write `tests/1330-merge-aird.md` (clean, conflict + take, prefer theirs, dry run, changeId noise, dangling); verify `clone-demo.sh` copies include the `.aird`
- [x] 4.3 Run cli-tester group 1330 on clone-demo copies with a `cli-test-runner` subagent; verify all pass and publish `results/latest.md`

## Workflow follow-up

- Commit and push to PR #20 after the judo-meta-esm PR with `add-esm-aird-merge` is green.
- Archive this change after review (sync `aird-merge` and the `model-merge` delta).
