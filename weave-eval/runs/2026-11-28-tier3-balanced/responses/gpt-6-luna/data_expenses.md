Your monthly expenses total **₹40,000**.

```weave
@weave 1 id: expenses title: "Monthly expenses"
data = [{category: "Rent", amount: 18000}, {category: "Food", amount: 9000}, {category: "Travel", amount: 4000}, {category: "Bills", amount: 3500}, {category: "Fun", amount: 5500}]
root = Column(gap: m) [
  Title("Expense breakdown", subtitle: "Monthly · ₹"),
  PieChart(data, value: "amount", label: "category", h: m),
  Table(data, cols: [col("Category", "category"), col("Amount", "amount")], totals: true),
  Metric("Total", sum(map(data, d => d.amount)), format: inr)
]
```
