Compare the effective daily cost of each plan.
```weave
@weave 1 id: mobile title: "Mobile plan costs"
root = Card(gap: m) [Table([{plan: "A", price: 299, days: 28, daily: 299 / 28}, {plan: "B", price: 719, days: 84, daily: 719 / 84}, {plan: "C", price: 2999, days: 365, daily: 2999 / 365}], cols: [col("Plan", "plan"), col("Price", "price"), col("Days", "days"), col("Cost/day", "daily")], sort: true)]
```
