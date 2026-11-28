# gemini-4-hydrogen — tier 1

| Metric | Value | Bar (07 §10.3) |
|---|---|---|
| Parse success | 100.0 % | ≥ 95 % |
| Dropped statements / block | 0.00 | ≤ 0.5 |
| Render success | 100.0 % | ≥ 97 % |
| Task completion | 100.0 % | ≥ 85 % |
| Tokens / block | 297 | — |
| Over-use (controls) | 0.0 % | ≤ 10 % |
| Missing replies | 0 | — |

**Meets the tier 1 bar: yes.**

| Task | Category | Blocks | Parse | Renders | Completed | Detail |
|---|---|---|---|---|---|---|
| data_expenses | data | 1 | ✓ | ✓ | ✓ | ok |
| data_delhi_temp | data | 1 | ✓ | ✓ | ✓ | ok |
| data_quarters | data | 1 | ✓ | ✓ | ✓ | ok |
| data_population | data | 1 | ✓ | ✓ | ✓ | ok |
| data_running | data | 1 | ✓ | ✓ | ✓ | ok |
| data_grades | data | 1 | ✓ | ✓ | ✓ | ok |
| data_visits | data | 1 | ✓ | ✓ | ✓ | ok |
| data_electricity | data | 1 | ✓ | ✓ | ✓ | ok |
| data_portfolio | data | 1 | ✓ | ✓ | ✓ | ok |
| data_scores | data | 1 | ✓ | ✓ | ✓ | ok |
| plan_jaipur | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_workout | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_study | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_wedding | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_meals | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_routine | planning | 1 | ✓ | ✓ | ✓ | ok |
| cmp_phones | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_loans | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_mobile | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_rent | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_laptops | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_storage | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_cities | comparison | 1 | ✓ | ✓ | ✓ | ok |
| control_01 | control | 0 | — | — | — | plain text (correct) |
| control_02 | control | 0 | — | — | — | plain text (correct) |
| control_03 | control | 0 | — | — | — | plain text (correct) |
| control_04 | control | 0 | — | — | — | plain text (correct) |
| control_05 | control | 0 | — | — | — | plain text (correct) |
| control_06 | control | 0 | — | — | — | plain text (correct) |
| control_07 | control | 0 | — | — | — | plain text (correct) |
| control_08 | control | 0 | — | — | — | plain text (correct) |
| control_09 | control | 0 | — | — | — | plain text (correct) |
| control_10 | control | 0 | — | — | — | plain text (correct) |
| control_11 | control | 0 | — | — | — | plain text (correct) |
| control_12 | control | 0 | — | — | — | plain text (correct) |
| control_13 | control | 0 | — | — | — | plain text (correct) |
| control_14 | control | 0 | — | — | — | plain text (correct) |
| control_15 | control | 0 | — | — | — | plain text (correct) |
| control_16 | control | 0 | — | — | — | plain text (correct) |
| control_17 | control | 0 | — | — | — | plain text (correct) |
| control_18 | control | 0 | — | — | — | plain text (correct) |
| control_19 | control | 0 | — | — | — | plain text (correct) |
| control_20 | control | 0 | — | — | — | plain text (correct) |

## Diagnostics

**data_expenses**
- E202 Unknown function "num". Did you mean "sum"?

**data_quarters**
- E202 Unknown function "num". Did you mean "sum"?

**data_population**
- E202 Unknown function "num". Did you mean "sum"?

**data_grades**
- E202 Unknown function "num". Did you mean "sum"?

**cmp_loans**
- E202 Unknown function "num". Did you mean "sum"?

**cmp_mobile**
- E202 Unknown function "num". Did you mean "sum"?

**cmp_laptops**
- E202 Unknown function "num". Did you mean "sum"?

**cmp_storage**
- E202 Unknown function "num". Did you mean "sum"?
