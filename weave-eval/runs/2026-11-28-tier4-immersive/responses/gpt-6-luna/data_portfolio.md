Here’s the allocation of your ₹10,00,000 portfolio:

```weave
@weave 1 id: portfolio title: "Portfolio allocation"
root = Column(gap: m) [Title("₹10,00,000 portfolio"), DonutChart(data, value: "amount", label: "asset", h: m), Table(data, cols: ["asset", "share", "amount"], totals: true)]
data = [{asset: "Equity", share: "60%", amount: 600000}, {asset: "Debt", share: "25%", amount: 250000}, {asset: "Gold", share: "10%", amount: 100000}, {asset: "Cash", share: "5%", amount: 50000}]
```
