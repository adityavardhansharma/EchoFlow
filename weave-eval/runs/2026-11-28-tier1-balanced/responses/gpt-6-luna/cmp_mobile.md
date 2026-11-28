Here’s the comparison.

```weave
@weave 1 id: cmp_mobile title: "Plan cost per day"
root = Card(gap: m) [
  Title("Plan cost per day"),
  Table(rows, cols: [col("Plan", "plan"), col("₹/day", "cost", format: currency(INR))])
]
rows = [{plan: "A", cost: 299 / 28}, {plan: "B", cost: 719 / 84}, {plan: "C", cost: 2999 / 365}]
```