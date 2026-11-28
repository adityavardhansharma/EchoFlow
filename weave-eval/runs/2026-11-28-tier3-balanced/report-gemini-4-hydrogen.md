# gemini-4-hydrogen — tier 3

| Metric | Value | Bar (07 §10.3) |
|---|---|---|
| Parse success | 100.0 % | ≥ 95 % |
| Dropped statements / block | 0.00 | ≤ 0.5 |
| Render success | 100.0 % | ≥ 97 % |
| Task completion | 96.0 % | ≥ 85 % |
| Tokens / block | 304 | — |
| Over-use (controls) | 0.0 % | ≤ 10 % |
| Missing replies | 0 | — |

**Meets the tier 3 bar: yes.**

| Task | Category | Blocks | Parse | Renders | Completed | Detail |
|---|---|---|---|---|---|---|
| calc_emi | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_tip | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_km_mi | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_bmi | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_compound | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_fd | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_temp | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_discount | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_fuel | calculators | 1 | ✓ | ✓ | ✓ | ok |
| calc_gst | calculators | 1 | ✓ | ✓ | ✓ | ok |
| data_expenses | data | 1 | ✓ | ✓ | ✓ | ok |
| data_delhi_temp | data | 1 | ✓ | ✓ | ✓ | ok |
| data_quarters | data | 1 | ✓ | ✓ | ✓ | ok |
| data_population | data | 1 | ✓ | ✓ | ✓ | ok |
| data_running | data | 1 | ✓ | ✓ | ✓ | ok |
| data_grades | data | 1 | ✓ | ✓ | ✗ | expected 95.56 ± 0.1; saw [1.0, 43.0, 45.0, 45.0, 2.0] |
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
| learn_spanish | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_photo | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_capitals | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_tables | learning | 1 | ✓ | ✓ | ✗ | text /81/ not found |
| learn_elements | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_interest | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_python | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_freedom | learning | 1 | ✓ | ✓ | ✓ | ok |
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

**calc_bmi**
- W407 "warning" isn't defined; treated as a plain word.
- W407 "success" isn't defined; treated as a plain word.
- W407 "error" isn't defined; treated as a plain word.

**plan_workout**
- W407 "primary" isn't defined; treated as a plain word.
- W407 "secondary" isn't defined; treated as a plain word.
- W407 "neutral" isn't defined; treated as a plain word.

**plan_routine**
- W407 "success" isn't defined; treated as a plain word.
- W407 "primary" isn't defined; treated as a plain word.
- W407 "secondary" isn't defined; treated as a plain word.

**learn_capitals**
- E210 TextField needs a state variable like $value as its first argument.
