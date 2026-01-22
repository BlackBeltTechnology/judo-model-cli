## 1. Schema Changes

- [x] 1.1 Update `addReferenceField()` in `CrossModelSchema.java` to add `limit` argument to multi-valued reference fields
- [x] 1.2 Update `addReferenceField()` to add `offset` argument with default value of 0
- [x] 1.3 Update `addReferenceField()` to add `where` argument using the appropriate WhereInput type for the reference's target EClass
- [x] 1.4 Ensure WhereInput types are accessible for nested reference targets (may require adjusting type building order)

## 2. Data Fetcher Updates

- [x] 2.1 Update the data fetcher for multi-valued references to extract `limit` argument from environment
- [x] 2.2 Update the data fetcher to extract `offset` argument from environment (default 0)
- [x] 2.3 Update the data fetcher to extract `where` argument from environment
- [x] 2.4 Apply `where` filters using existing `applyWhereFiltersToEObjects()` method
- [x] 2.5 Apply `offset` using stream `.skip()` operation
- [x] 2.6 Apply `limit` using stream `.limit()` operation
- [x] 2.7 Ensure `totalCount` reflects count after filtering but before pagination

## 3. Testing

- [x] 3.1 Test `limit` argument on nested attributes collection
- [x] 3.2 Test `offset` argument on nested attributes collection
- [x] 3.3 Test combined `limit` and `offset` on nested collection
- [x] 3.4 Test `where` argument with String filter (eq, contains, startsWith, endsWith, regex)
- [x] 3.5 Test `where` argument with Boolean filter (eq)
- [x] 3.6 Test `where` argument with Int filter (eq, gt, lt, gte, lte)
- [x] 3.7 Test combined `where`, `limit`, and `offset` arguments
- [x] 3.8 Test deeply nested pagination (e.g., entity → operations → parameters)
- [x] 3.9 Test that `totalCount` returns filtered count (not paginated count)
- [x] 3.10 Test default behavior (no arguments) still returns all items

## 4. Documentation

- [x] 4.1 Update CLI help examples to show nested pagination/filtering
- [x] 4.2 Update skill documentation with nested query examples