```weave
@weave 1 id: portfolio title: "Portfolio allocation"
data = [{asset: "Equity", share: 60, amount: 600000}, {asset: "Debt", share: 25, amount: 250000}, {asset: "Gold", share: 10, amount: 100000}, {asset: "Cash", share: 5, amount: 50000}]
root = Column(gap: m) [
  Title("Portfolio allocation", subtitle: "Total · ₹10,00,000"),
  PieChart(data, value: "share", label: "asset", h: m),
  Table(data, cols: [col("Asset", "asset"), col("Allocation", "share"), col("Amount (₹)", "amount")], totals: true)
]
```
