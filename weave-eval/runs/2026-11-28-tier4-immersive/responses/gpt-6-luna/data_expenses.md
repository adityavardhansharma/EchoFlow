Your listed expenses total **₹40,000**.

```weave
@weave 1 id: expenses title: "Monthly expenses"
root = Column(gap: m) [
  Title("Spending breakdown"),
  DonutChart(data, value: "amount", label: "category", h: m),
  Table(data, cols: ["category", "amount"], totals: true),
  Metric("Total", 40000, format: inr, tone: primary)
]
data = [{category: "Rent", amount: 18000}, {category: "Food", amount: 9000}, {category: "Travel", amount: 4000}, {category: "Bills", amount: 3500}, {category: "Fun", amount: 5500}]
```
