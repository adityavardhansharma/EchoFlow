Here is a cost-per-day comparison of the three mobile plans.

```weave
@weave 1 id: cmp_mobile title: "Mobile Plan Comparison"
root = Card(gap: m) [
  Title("Mobile Plans by Cost/Day", subtitle: "Effective daily and 30-day equivalent cost", icon: "smartphone"),
  Stat [
    Metric("Plan A (28d)", perDayA, format: num(2), prefix: "₹", suffix: "/day", tone: neutral),
    Metric("Plan B (84d)", perDayB, format: num(2), prefix: "₹", suffix: "/day", tone: secondary),
    Metric("Plan C (365d)", perDayC, format: num(2), prefix: "₹", suffix: "/day", tone: primary)
  ],
  BarChart(rows, x: "plan", y: "cost_per_day", h: m),
  Table(rows, sort: true),
  Callout("Plan C is the best value at **₹{round(perDayC, 2)}/day**, saving **{round((perDayA - perDayC) * 365, 0) | inr}/year** over Plan A.", kind: success)
]
plans = [
  {plan: "Plan A", price_inr: 299, days: 28},
  {plan: "Plan B", price_inr: 719, days: 84},
  {plan: "Plan C", price_inr: 2999, days: 365}
]
rows = map(plans, p => {plan: p.plan, price_inr: p.price_inr, days: p.days, cost_per_day: round(p.price_inr / p.days, 2)})
perDayA = 299 / 28
perDayB = 719 / 84
perDayC = 2999 / 365
```
