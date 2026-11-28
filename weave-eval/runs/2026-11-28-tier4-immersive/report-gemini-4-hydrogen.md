# gemini-4-hydrogen — tier 4

| Metric | Value | Bar (07 §10.3) |
|---|---|---|
| Parse success | 96.7 % | ≥ 95 % |
| Dropped statements / block | 0.00 | ≤ 0.5 |
| Render success | 100.0 % | ≥ 97 % |
| Task completion | 98.3 % | ≥ 85 % |
| Tokens / block | 288 | — |
| Over-use (controls) | 0.0 % | ≤ 10 % |
| Missing replies | 0 | — |

**Meets the tier 4 bar: yes.**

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
| learn_spanish | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_photo | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_capitals | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_tables | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_elements | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_interest | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_python | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_freedom | learning | 1 | ✓ | ✓ | ✓ | ok |
| learn_pythagoras | learning | 1 | ✗ | ✓ | ✓ | ok |
| cmp_phones | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_loans | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_mobile | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_ev | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_rent | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_laptops | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_fd_equity | comparison | 1 | ✓ | ✓ | ✗ | expected 196715.14 ± 983.5757000000001; saw [7.0, 12.0, 100000.0, 10.0, 7.0, 12.0, 100000.0, 10.0, 10.0, 7.0, 200000.0, 2.0] |
| cmp_storage | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_cities | comparison | 1 | ✓ | ✓ | ✓ | ok |
| cmp_cards | comparison | 1 | ✓ | ✓ | ✓ | ok |
| play_dice | play | 1 | ✓ | ✓ | ✓ | ok |
| play_ttt | play | 1 | ✓ | ✓ | ✓ | ok |
| play_bounce | play | 1 | ✓ | ✓ | ✓ | ok |
| play_reaction | play | 1 | ✓ | ✓ | ✓ | ok |
| play_counter | play | 1 | ✓ | ✓ | ✓ | ok |
| play_guess | play | 1 | ✓ | ✓ | ✓ | ok |
| play_pendulum | play | 1 | ✓ | ✓ | ✓ | ok |
| play_snake | play | 1 | ✓ | ✓ | ✓ | ok |
| play_memory | play | 1 | ✓ | ✓ | ✓ | ok |
| play_breath | play | 1 | ✗ | ✓ | ✓ | ok |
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
- W407 "info" isn't defined; treated as a plain word.
- W407 "success" isn't defined; treated as a plain word.
- W407 "warning" isn't defined; treated as a plain word.
- W407 "error" isn't defined; treated as a plain word.

**learn_pythagoras**
- E109 Text: too many unnamed arguments; name them.
- W401 Text: ignored unknown "fill".

**play_reaction**
- W407 "warning" isn't defined; treated as a plain word.
- W407 "success" isn't defined; treated as a plain word.
- W407 "error" isn't defined; treated as a plain word.
- W407 "primary" isn't defined; treated as a plain word.

**play_snake**
- E202 Unknown function "rect". Did you mean "get"?
- E204 circle needs "x".

**play_breath**
- E109 Text: too many unnamed arguments; name them.
- W401 Text: ignored unknown "fill".
- W407 "primary" isn't defined; treated as a plain word.
- W407 "tertiary" isn't defined; treated as a plain word.
- W407 "secondary" isn't defined; treated as a plain word.
