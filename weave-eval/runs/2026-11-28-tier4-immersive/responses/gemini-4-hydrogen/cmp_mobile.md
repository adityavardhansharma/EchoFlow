Here is a comparison of the three mobile plans ranked by effective cost per day and projected annual spend.

```weave
@weave 1 id: cmp_mobile title: "Mobile plan value"
plans = [
  {Plan: "Plan A", Price: 299, Days: 28, Per_day: round(299 / 28, 2), Yearly: round(299 / 28 * 365, 0)},
  {Plan: "Plan B", Price: 719, Days: 84, Per_day: round(719 / 84, 2), Yearly: round(719 / 84 * 365, 0)},
  {Plan: "Plan C", Price: 2999, Days: 365, Per_day: round(2999 / 365, 2), Yearly: 2999}
]
root = Card(gap: m, enter: fade) [
  Title("Mobile plans by cost/day", icon: "smartphone"),
  Stat [
    Metric("Plan A", 299 / 28, format: dec(2), prefix: "₹", suffix: "/day", tone: warning),
    Metric("Plan B", 719 / 84, format: dec(2), prefix: "₹", suffix: "/day", tone: secondary),
    Metric("Plan C", 2999 / 365, format: dec(2), prefix: "₹", suffix: "/day", tone: success)
  ],
  BarChart(plans, x: "Plan", y: "Per_day", h: s),
  Table(plans, sort: true),
  Callout("Plan C is the cheapest at ₹{2999 / 365 | dec(2)}/day—saving {round(299 / 28 * 365 - 2999, 0) | inr} a year over Plan A.", kind: success)
]
```
