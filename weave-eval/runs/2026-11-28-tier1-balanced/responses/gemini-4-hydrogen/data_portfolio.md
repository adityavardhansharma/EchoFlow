Here is your ₹10,00,000 portfolio allocation charted and broken down by rupee amount.

```weave
@weave 1 id: data_portfolio title: "Portfolio Allocation"
root = Card(gap: m) [
  Title("Portfolio Allocation", subtitle: "Total corpus: {total | inr}"),
  Stat [
    Metric("Total Value", total, format: inr, tone: primary),
    Metric("Largest Holding", top.asset, suffix: " ({top.pct}%)", tone: success)
  ],
  Chart(items, polar: true, h: m) [
    arc(value: "amount", label: "asset")
  ],
  Table(items, cols: [
    col("Asset Class", "asset"),
    col("Weight (%)", "pct", format: int, align: end),
    col("Amount", "amount", format: inr, align: end)
  ])
]
total = 1000000
raw = [
  {asset: "Equity", pct: 60},
  {asset: "Debt", pct: 25},
  {asset: "Gold", pct: 10},
  {asset: "Cash", pct: 5}
]
items = raw |> map(a => merge(a, {amount: round(total * a.pct / 100, 0)}))
top = first(sortBy(items, "amount", desc: true))
```

Your ₹10,00,000 breaks down into **₹6,00,000** in Equity, **₹2,50,000** in Debt, **₹1,00,000** in Gold, and **₹50,000** in Cash.
