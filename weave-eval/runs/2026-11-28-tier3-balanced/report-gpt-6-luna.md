# gpt-6-luna — tier 3

| Metric | Value | Bar (07 §10.3) |
|---|---|---|
| Parse success | 100.0 % | ≥ 95 % |
| Dropped statements / block | 0.00 | ≤ 0.5 |
| Render success | 100.0 % | ≥ 97 % |
| Task completion | 86.0 % | ≥ 85 % |
| Tokens / block | 143 | — |
| Over-use (controls) | 0.0 % | ≤ 10 % |
| Missing replies | 0 | — |

**Meets the tier 3 bar: yes.**

| Task | Category | Blocks | Parse | Renders | Completed | Detail |
|---|---|---|---|---|---|---|
| calc_emi | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_tip | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_km_mi | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_bmi | calculators | 1 | ✓ | ✓ | ✗ | expected 22.857 ± 0.05; saw [70.0, 175.0, 228571.4] |
| calc_compound | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_fd | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_temp | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_discount | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_fuel | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_gst | calculators | 1 | ✓ | ✓ | ✓ | ok |
| data_expenses | data | 1 | ✓ | ✓ | ✓ | ok |
| data_delhi_temp | data | 1 | ✓ | ✓ | ✗ | text /may/ not found |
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
| plan_packing | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_study | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_budget | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_wedding | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_meals | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_routine | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_savings | planning | 1 | ✓ | ✓ | ✓ | ok |
| plan_morning | planning | 1 | ✓ | ✓ | ✓ | ok |
| learn_solar | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_spanish | learning | 1 | ✓ | ✓ | ✗ | nothing to interact with |
| learn_photo | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_capitals | learning | 0 | — | — | ✗ | no weave block |
| learn_tables | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_elements | learning | 0 | — | — | ✗ | no weave block |
| learn_interest | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_python | learning | 1 | ✓ | ✓ | ✗ | nothing to interact with |
| learn_freedom | learning | 0 | — | — | ✗ | no weave block |
| learn_pythagoras | learning | 1 | ✓ | ✓ | ✓ | ok |
| cmp_phones | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_loans | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_mobile | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_ev | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_rent | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_laptops | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_fd_equity | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_storage | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_cities | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_cards | comparison | 1 | ✓ | ✓ | ✓ | ok |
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

**calc_tip**
- W401 TextField: ignored unknown "min".

**calc_bmi**
- W401 TextField: ignored unknown "min".

**calc_discount**
- W401 TextField: ignored unknown "min".

**calc_fuel**
- W401 TextField: ignored unknown "min".

**calc_gst**
- W401 TextField: ignored unknown "min".

**cmp_phones**
- W401 Table: ignored unknown "columns".

**cmp_laptops**
- W401 Table: ignored unknown "columns".

**cmp_storage**
- W401 Table: ignored unknown "columns".
