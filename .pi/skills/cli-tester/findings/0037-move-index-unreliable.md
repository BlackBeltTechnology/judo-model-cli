# 0037 — `move --index` reports unchanged; `--before <short name>` fails

**Status: open.**

Source: model-reconstruction (SimpleOrderManagement), 2026-10-27. 3 commands.

## What happens

`move SimpleOrderManagement::AddressDTO.addressLine2 --index 1` printed `unchanged` while the attribute order stayed wrong. `move …AddressDTO.addressLine1 --before AddressDTO.city` → `error Sibling not found in container: AddressDTO.city`. Workaround: `--before/--after` with full FQNs.

## Expected / fix direction

`--index` is the position in the element's own containment list; a short sibling name resolves within the container.
