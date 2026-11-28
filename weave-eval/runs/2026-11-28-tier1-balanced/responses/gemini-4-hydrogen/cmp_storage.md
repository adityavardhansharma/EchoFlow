Here is how the three cloud storage plans compare by cost per GB per month.

```weave
@weave 1 id: cmp_storage title: "Cloud Storage Comparison"
root = Card(gap: m) [
  Title("Cloud Storage Cost per GB", subtitle: "Monthly price per GB (using 2 TB = 2,000 GB)"),
  Stat [
    Metric("100 GB", perGbFor("100 GB"), prefix: "₹", suffix: "/GB", format: num(2), tone: error),
    Metric("200 GB", perGbFor("200 GB"), prefix: "₹", suffix: "/GB", format: num(2), tone: info),
    Metric("2 TB", perGbFor("2 TB"), prefix: "₹", suffix: "/GB", format: num(2), tone: success)
  ],
  BarChart(plans, x: "plan", y: "perGb", h: m),
  Table(plans, cols: [
    col("Plan", "plan"),
    col("GB", "gb", format: int, align: end),
    col("Price / Mo", "price", format: inr, align: end),
    col("₹ / GB", "perGb", format: num(2), align: end)
  ])
]
raw = [
  {plan: "100 GB", gb: 100, price: 130},
  {plan: "200 GB", gb: 200, price: 210},
  {plan: "2 TB", gb: 2000, price: 650}
]
plans = raw |> map(p => merge(p, {perGb: round(p.price / p.gb, 2)}))
fn perGbFor(name) = find(plans, p => p.plan == name).perGb
```

The **2 TB** tier is by far the cheapest per gigabyte at **₹0.33/GB/month**—four times cheaper per GB than the 100 GB plan (₹1.30/GB).
