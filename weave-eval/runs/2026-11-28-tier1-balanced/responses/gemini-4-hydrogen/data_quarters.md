Here are your quarterly sales with the yearly total and quarterly average.

```weave
@weave 1 id: data_quarters title: "Quarterly Sales"
root = Card(gap: m) [
  Title("Quarterly Sales", subtitle: "In ₹ lakh"),
  Stat [
    Metric("Yearly Total", total, prefix: "₹", suffix: " L", format: int, tone: primary),
    Metric("Quarterly Avg", avgSales, prefix: "₹", suffix: " L", format: num(1)),
    Metric("Best Quarter", best.quarter, suffix: " (₹{best.sales} L)", tone: success)
  ],
  BarChart(quarters, x: "quarter", y: "sales", h: m),
  Table(quarters, cols: [
    col("Quarter", "quarter"),
    col("Sales (₹ L)", "sales", format: int, align: end),
    col("Share (%)", "share", format: num(1), align: end)
  ])
]
raw = [
  {quarter: "Q1", sales: 120},
  {quarter: "Q2", sales: 150},
  {quarter: "Q3", sales: 90},
  {quarter: "Q4", sales: 200}
]
total = sum(raw |> map(q => q.sales))
avgSales = round(avg(raw |> map(q => q.sales)), 1)
quarters = raw |> map(q => merge(q, {share: round(q.sales * 100 / total, 1)}))
best = first(sortBy(quarters, "sales", desc: true))
```

Yearly sales total **₹560 lakh** (₹5.60 crore), averaging **₹140 lakh** per quarter, with a strong finish in **Q4 (₹200 lakh)** after a dip in Q3.
