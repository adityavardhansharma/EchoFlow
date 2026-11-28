Here is how the three mobile plans compare on daily cost.

```weave
@weave 1 id: cmp_mobile title: "Mobile Plan Comparison"
root = Card(gap: m) [
  Title("Mobile Plans by Cost per Day", subtitle: "Effective daily rate across validity periods"),
  Stat [
    Metric("Plan A / day", rateFor("Plan A"), prefix: "₹", format: num(2), tone: error),
    Metric("Plan B / day", rateFor("Plan B"), prefix: "₹", format: num(2), tone: info),
    Metric("Plan C / day", rateFor("Plan C"), prefix: "₹", format: num(2), tone: success)
  ],
  BarChart(plans, x: "plan", y: "perDay", h: m),
  Table(plans, cols: [
    col("Plan", "plan"),
    col("Price", "price", format: inr, align: end),
    col("Days", "days", format: int, align: end),
    col("₹ / Day", "perDay", format: num(2), align: end)
  ])
]
raw = [
  {plan: "Plan A", price: 299, days: 28},
  {plan: "Plan B", price: 719, days: 84},
  {plan: "Plan C", price: 2999, days: 365}
]
plans = raw |> map(p => merge(p, {perDay: round(p.price / p.days, 2)}))
fn rateFor(name) = find(plans, p => p.plan == name).perDay
```

**Plan C** is the best value at **₹8.22/day** (saving ~23% compared to Plan A's ₹10.68/day), with **Plan B** close behind at **₹8.56/day** if you prefer a shorter commitment.
