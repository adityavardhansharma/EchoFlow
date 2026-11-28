Here is a visual breakdown and table of your monthly expenses with the total.

```weave
@weave 1 id: data_expenses title: "Monthly Expenses"
root = Card(gap: m) [
  Title("Monthly Expenses", subtitle: "Breakdown by category"),
  Stat [
    Metric("Total Spend", total, format: inr, tone: primary),
    Metric("Top Category", top.category, suffix: " ({top.share}%)", tone: warning)
  ],
  BarChart(expenses, x: "category", y: "amount", h: m),
  Table(expenses, cols: [
    col("Category", "category"),
    col("Amount", "amount", format: inr, align: end),
    col("Share (%)", "share", format: num(1), align: end)
  ]),
  Callout("Total monthly expenses: {total | inr}", kind: info)
]
raw = [
  {category: "Rent", amount: 18000},
  {category: "Food", amount: 9000},
  {category: "Fun", amount: 5500},
  {category: "Travel", amount: 4000},
  {category: "Bills", amount: 3500}
]
total = sum(raw |> map(e => e.amount))
expenses = raw |> map(e => merge(e, {share: round(e.amount * 100 / total, 1)}))
top = first(sortBy(expenses, "amount", desc: true))
```

Your monthly expenses total **₹40,000**, with Rent (45%) and Food (22.5%) accounting for just over two-thirds of your budget.
