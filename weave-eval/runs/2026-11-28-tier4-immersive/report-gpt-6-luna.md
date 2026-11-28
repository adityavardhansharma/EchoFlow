# gpt-6-luna — tier 4

| Metric | Value | Bar (07 §10.3) |
|---|---|---|
| Parse success | 96.7 % | ≥ 95 % |
| Dropped statements / block | 0.03 | ≤ 0.5 |
| Render success | 96.7 % | ≥ 97 % |
| Task completion | 91.7 % | ≥ 85 % |
| Tokens / block | 133 | — |
| Over-use (controls) | 0.0 % | ≤ 10 % |
| Missing replies | 0 | — |

**Meets the tier 4 bar: no.**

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
| data_portfolio | data | 1 | ✓ | ✓ | ✗ | expected 600000.0 ± 3000.0; saw [1000000.0, 1000000.0] |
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
| learn_capitals | learning | 1 | ✓ | ✓ | ✗ | text /mumbai\|chennai\|kolkata\|bengaluru\|bangalore\|jaipur\|lucknow\|patna\|bhopal\|hyderabad\|thiruvananthapuram\|gandhinagar\|dispur\|shimla\|raipur\|ranchi |
| learn_tables | learning | 1 | ✓ | ✓ | ✓ | ok |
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
| play_dice | play | 1 | ✓ | ✓ | ✓ | ok |
| play_ttt | play | 1 | ✗ | ✗ | ✗ | no renderable root |
| play_bounce | play | 1 | ✓ | ✓ | ✓ | ok |
| play_reaction | play | 1 | ✓ | ✓ | ✓ | ok |
| play_counter | play | 1 | ✓ | ✓ | ✓ | ok |
| play_guess | play | 1 | ✓ | ✓ | ✓ | ok |
| play_pendulum | play | 1 | ✓ | ✓ | ✓ | ok |
| play_snake | play | 1 | ✓ | ✓ | ✓ | ok |
| play_memory | play | 1 | ✗ | ✗ | ✗ | no renderable root |
| play_breath | play | 1 | ✓ | ✓ | ✗ | nothing to interact with |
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

**calc_compound**
- W407 "x" isn't defined; treated as a plain word.
- E204 line needs "y".

**plan_study**
- W401 Table: ignored unknown "columns".

**play_dice**
- E204 Metric needs "value".

**play_ttt**
- E101 Line 7: can't read this statement near "i".

**play_pendulum**
- W401 line: ignored unknown "tone".
- W407 "l" isn't defined; treated as a plain word.

**play_snake**
- E202 Unknown function "rect". Did you mean "get"?

**play_memory**
- E101 Line 8: can't read this statement near "for".
