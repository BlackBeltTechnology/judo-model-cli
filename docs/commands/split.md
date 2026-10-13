# split Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > split

Split a UI container in two Groups, like the Designer's *Split horizontally / vertically*.

## Synopsis

```bash
judo-cli -m <model> split <container> --layout VERTICAL|HORIZONTAL [--dry-run]
```

## Description

Runs `EsmUtils.splitContainer`. `VERTICAL` gives `Top` and `Bottom`, `HORIZONTAL` gives
`Left` and `Right`. The existing components move into the first group.

```
$ judo-cli -m model.model split rackinspect::entities::User::User_View_Edit --layout VERTICAL --dry-run
dry-run created Group rackinspect::entities::User::User_View_Edit::Bottom
dry-run created Group rackinspect::entities::User::User_View_Edit::Top (+2 contained)
```

---

**Previous**: [fill](fill.md) | **Next**: [status](status.md)
