Here’s how your ₹10,00,000 portfolio is allocated by asset class.

```weave
@weave 1 id: portfolio title: "Portfolio allocation"
root = Card(gap: m) [
  Title("Portfolio allocation", subtitle: "Total: ₹10,00,000"),
  Chart(assets, x: "asset", y: "amount", polar: true, h: m) [
    arc(value: "amount", label: "asset")
  ],
  Table(assets, cols: [col("Asset", "asset"), col("Share", "share", format: percent), col("Amount", "amount", format: inr)])
]
assets = [
  {asset: "Equity", share: 0.60, amount: 600000}, {asset: "Debt", share: 0.25, amount: 250000},
  {asset: "Gold", share: 0.10, amount: 100000}, {asset: "Cash", share: 0.05, amount: 50000}
]
```
