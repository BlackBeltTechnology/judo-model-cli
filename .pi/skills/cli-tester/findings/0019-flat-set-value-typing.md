# 0019 — `--set` value typing ignores the field type

**Status: closed (2026-10-27).** Flat values reach the server as text and are converted with the target field's type (`ApiMigrationRegressionTest.flatValuesAreTypedByTheField`).

Source: reconstruction-test (northwind), northwind: 30 units missing (measures), 3 defaultExpression values.

## What happens

`create`/`update --set f=v` guesses a JSON type from the text instead of using the field's type.

## Repro

- `create -t Unit ... --set rateDividend=0.001` -> `error Variable 'in' has an invalid value: Expected a Number input, but it was a 'String'` (decimal numbers on EDouble/BigDecimal fields; integers pass only without a decimal point)
- `update ...OrderItem.quantity --set defaultExpression=1` -> `Expected a String input, but it was a 'Integer'` (numeric-looking text on a String field)
- `create -t Unit --schema rateDividend` shows `string` while the input must be a number

## Expected / fix direction

Convert the text by the target feature's EDataType (EString stays text, EDouble/EBigDecimal parse decimals, booleans/enums as today). `--schema` shows the real type.
