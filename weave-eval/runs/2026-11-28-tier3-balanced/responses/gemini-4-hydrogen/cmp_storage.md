Here is a price-per-GB comparison for the three cloud storage plans.

```weave
@weave 1 id: cmp_storage title: "Cloud Storage Comparison"
root = Card(gap: m) [
  Title("Cloud Storage Plans", subtitle: "Monthly price per GB (2 TB = 2,000 GB)", icon: "cloud"),
  Stat [
    Metric("100 GB", 130 / 100, format: num(2), prefix: "₹", suffix: "/GB", tone: tertiary),
    Metric("200 GB", 210 / 200, format: num(2), prefix: "₹", suffix: "/GB", tone: secondary),
    Metric("2 TB", 650 / 2000, format: num(2), prefix: "₹", suffix: "/GB", tone: primary)
  ],
  BarChart(rows, x: "plan", y: "inr_per_gb", h: m),
  Table(rows, sort: true),
  Callout("The 2 TB plan is **4x cheaper per GB** than the 100 GB plan.", kind: info)
]
plans = [
  {plan: "100 GB", gb: 100, price_inr: 130},
  {plan: "200 GB", gb: 200, price_inr: 210},
  {plan: "2 TB", gb: 2000, price_inr: 650}
]
rows = map(plans, p => {plan: p.plan, gb: p.gb, price_inr: p.price_inr, inr_per_gb: round(p.price_inr / p.gb, 3)})
```
