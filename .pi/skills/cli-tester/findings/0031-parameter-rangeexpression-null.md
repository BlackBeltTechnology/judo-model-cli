# 0031 — Operation input Parameter gets `rangeExpression` null instead of ""

**Status: ignored, reference history.** judo-meta-esm confirmed: the Designer also creates the input Parameter via `setInputType` without `rangeExpression`; `""` comes only from the Range expression text box (enabled when `rangeType` is DERIVED), the same kind of leftover as `filter=""`.

Source: model-reconstruction (DebateTest, judo-tatami-tests), 2026-10-27. 4 parameters.

## What happens

`create -t Operation … -s input=DebateTest::CreateArgumentInput` creates a Parameter with `rangeExpression` unset. The Designer stores `rangeExpression=""`. Workaround: `update '<op>/input' -s rangeExpression=`.

## Expected / fix direction

Create the input Parameter through the Designer creator (EsmUtils), which sets the empty expression.
