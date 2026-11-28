Here is your monthly expense breakdown as an interactive chart and sortable table with the total.

```weave
@weave 1 id: monthly_expenses title: "Monthly expenses"
$view = "Donut"
expenses = [
  {Category: "Rent", Amount: 18000},
  {Category: "Food", Amount: 9000},
  {Category: "Fun", Amount: 5500},
  {Category: "Travel", Amount: 4000},
  {Category: "Bills", Amount: 3500}
]
root = Card(gap: m, enter: fade) [
  Title("Monthly expenses", icon: "account_balance_wallet"),
  Metric("Total spending", total, format: inr, tone: primary, size: l),
  Segmented($view, options: ["Donut", "Bars"]),
  when($view == "Donut", DonutChart(expenses, value: "Amount", label: "Category", h: m)),
  when($view == "Bars", BarChart(expenses, x: "Category", y: "Amount", h: m)),
  Table(rows, sort: true)
]
total = sum(map(expenses, e => e.Amount))
rows = map(expenses, e => {Category: e.Category, Amount_INR: e.Amount, Share_pct: round(e.Amount / total * 100, 1)})
on change($view) -> !haptic(tick)
```
