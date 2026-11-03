# 0033 — `create` fails once with "Activated transaction while another is active"

**Status: closed (rackinspect run, R11).** Root cause: edit commands did not hold the model lock while the persistence thread serialized the model under it; the overlap corrupted the open EMF transaction ("transaction already active", "domain is null"). Every command now runs under the lock and `EsmTransaction` refuses a step without it (`WriteReportingTest.editTransactionRequiresTheModelLock`); repro loop 2/400 failures before, 0/632 after.

Source: model-reconstruction (DebateTest, 2nd run), 2026-10-27. 1 of ~600 calls.

## What happens

`create -t Operation -n voteUp --ns DebateTest::Con --set body=…` failed with
`IllegalStateException: Activated transaction while another is active` (EsmTransaction.run → ModelSnapshots.copy → ResourceImpl.save), then `error Activated transaction while another is active`. Nothing was created; the same call succeeded on retry.

## Expected / fix direction

Likely a race between the command's snapshot save and another save on the same resource (autosave / persistence thread). Reproduce under load (systematic-debugging), then serialise the snapshot save with the model lock.
