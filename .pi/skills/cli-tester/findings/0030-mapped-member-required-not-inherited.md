# 0030 — MAPPED DataMember does not take `required` from its binding

Source: model-reconstruction (DebateTest, judo-tatami-tests), 2026-10-27. 6 members.

## What happens

`create -t DataMember -n title --ns DebateTest::ProTO -s memberType=MAPPED -s binding=DebateTest::Argument.title -s dataType=…` creates the member with `required=false`. EVL then reports "Required flag of data member … must match the required flag of its binding". It only clears after `update -s required=true`.

## Expected / fix direction

When the binding is set, copy `required` from the bound member, as the Designer's binding setter does. Find the EsmUtils route during API migration (task 4.x).
