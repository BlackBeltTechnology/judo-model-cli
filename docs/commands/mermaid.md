# mermaid Command

**Navigation**: [Documentation Hub](../index.md) > [Commands](index.md) > mermaid

Draw the model as Mermaid classDiagrams. Read-only.

## Synopsis

```bash
judo-cli -m <model> mermaid model [--scope <ref>] [--depth <n>] [--split aggregate|package|none]
                                  [--kinds entity,enum,transfer,actor,operation]
                                  [--members types|names|none] [--md]
judo-cli mermaid from <file|->
judo-cli -m <model> query esm <Type> [--where ...] --mermaid
judo-cli -m <model> graphql '<query>' --mermaid
```

## mermaid model

Draws the **in-memory** ESM model, so unsaved edits are included. Output goes to stdout;
redirect it to a file (`> diagrams.md`).

| Option | Default | Meaning |
|--------|---------|---------|
| `--scope <ref>` | whole model | Model, package or element: FQN, `id:<xmi:id>` or unique short name |
| `--depth <n>` | `0` | With an element scope: also draw elements up to `n` relations away (in and out) |
| `--split` | `aggregate` | `aggregate`: one diagram per aggregate root (the root plus everything it contains by composition); `package`: one per package; `none`: one diagram |
| `--kinds` | `entity,enum` | Which elements become classes; `operation` adds method rows |
| `--members` | `types` | `types` (`+String name [1]`), `names` (`+name`), `none` |
| `--md` | off | Markdown: `## <title>` and a fenced `mermaid` block per diagram. Always on when there is more than one diagram |

With `--split aggregate`, entities that contain nothing go into one `standalone` diagram,
transfer objects into their mapped entity's diagram (unmapped ones into `transfer objects`),
actors into `actors`, and enums appear wherever an attribute uses them.

### What is drawn

| Model | Mermaid |
|-------|---------|
| EntityType | `<<Entity>>`, or `<<Abstract Entity>>` |
| Attribute | `+String name [1]` (required), `+Integer /age` (derived) |
| Relation | `A --> "0..1" B : name`; composition `*--`, aggregation `o--`; cardinality at the target end |
| Two-way relation | One line: `A "1" -- "*" B : orders / customer` |
| Generalization | `Super <\|-- Sub` |
| Enumeration | `<<Enumeration>>` with its members; `A ..> Enum : attribute` |
| Transfer object | `<<Transfer>>`; `T ..> E : maps` |
| Actor | `<<Actor>>`; `A ..> P : principal` |
| Operation (`--kinds operation`) | `+name(Input) Output` |
| Target outside the diagram | Empty class `<<external>>` |

Class ids are the simple names; when two classes in one diagram share a name, the id comes
from the FQN and the box shows the simple name.

### Examples

```bash
judo-cli -m model.model mermaid model --md > docs/domain/diagrams.md     # one diagram per aggregate
judo-cli -m model.model mermaid model --scope app::entities::Order --depth 1
judo-cli -m model.model mermaid model --split package --kinds entity,enum,transfer,actor,operation --md
```

```
$ judo-cli -m model.model mermaid model --scope app::entities::Order --depth 1 --members none
classDiagram
  class Customer {
    <<Entity>>
  }
  class Order {
    <<Entity>>
  }
  class OrderLine {
    <<Entity>>
  }
  Customer "1" -- "*" Order : orders / customer
  Order *-- "*" OrderLine : lines
```

### Size warning

Mermaid renderers refuse diagrams above about 500 edges or 50 000 characters. Such a diagram
is still printed, with:

```
warn diagram model has 120 classes / 640 edges (Mermaid renders up to 500 edges / 50000 chars)
fix narrow it: --scope <package or element>, --split aggregate, or --members none
```

## query / graphql --mermaid

`--mermaid` prints the result as a classDiagram after the JSON (`-q`: only the diagram).

- `query esm <EntityType|TransferObjectType|EnumerationType|ActorType> --mermaid` **without
  `--select`** draws full classes with the same mapping as `mermaid model`.
- With `--select`, and for other types and models (psm, asm, rdbms, ui), the queried fields are
  drawn as they are.
- `graphql ... --mermaid` draws the queried fields; query `lower upper relationKind` on
  relations and `partner { name lower upper }` on two-way relations to get cardinality, arrow
  kinds and one line per two-way pair.
- A result with errors is not drawn: `error ...` lines, exit 2.

## mermaid from

Converts saved `query`/`graphql` JSON output into a classDiagram. Runs without the daemon and
without a model; `-` reads stdin.

```bash
judo-cli -m model.model query esm EntityType --select fqn,name,_type -q > out.json
judo-cli mermaid from out.json
judo-cli -m model.model query esm EntityType --select fqn,name -q | judo-cli mermaid from -
```

Input with `errors` prints `error ...` lines and exits 2.

## Exit Codes

| Code | Meaning |
|------|---------|
| 0 | Diagram printed |
| 2 | Bad option value, unknown scope, nothing to draw, or the input has errors (`error` + `valid`/`fix` lines) |

## See Also

- [query](query.md), [graphql](graphql.md)

---

**Previous**: [status](status.md) | **Next**: [save](save.md)
