Your listed monthly expenses total **₹40,000**.

```weave
@weave 1 id: expense_breakdown title: "Monthly expenses"
root = Card(gap: m) [
  Title("Expense breakdown", subtitle: "Total: ₹40,000 per month"),
  BarChart(items, x: "category", y: "amount", horizontal: true, h: m),
  Table(items, cols: [col("Category", "category"), col("Amount", "amount", format: inr)], totals: true)
]
items = [
  {category: "Rent", amount: 18000}, {category: "Food", amount: 9000},
  {category: "Travel", amount: 4000}, {category: "Bills", amount: 3500},
  {category: "Fun", amount: 5500}
]
```
