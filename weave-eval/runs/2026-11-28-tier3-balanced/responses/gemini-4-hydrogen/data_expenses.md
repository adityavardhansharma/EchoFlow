Here is your monthly expense breakdown shown as a chart and a sortable table with the total.

```weave
@weave 1 id: data_expenses title: "Monthly Expenses"
$view = "donut"
root = Card(gap: m) [
  Title("Monthly Expenses", subtitle: "Breakdown across 5 categories", icon: "account_balance_wallet"),
  Metric("Total monthly expenses", total, format: inr, tone: primary),
  Segmented($view, options: ["donut", "bar"], labels: ["Share", "Bar chart"]),
  when($view == "donut", DonutChart(expenses, value: "amount", label: "category", h: m)),
  when($view == "bar", BarChart(expenses, x: "category", y: "amount", h: m)),
  Table(rows, sort: true)
]
expenses = [
  {category: "Rent", amount: 18000},
  {category: "Food", amount: 9000},
  {category: "Travel", amount: 4000},
  {category: "Bills", amount: 3500},
  {category: "Fun", amount: 5500}
]
total = sum(map(expenses, e => e.amount))
rows = map(expenses, e => {category: e.category, amount_inr: e.amount, share_pct: round(e.amount / total * 100, 1)})
on change($view) -> !haptic(tick)
```
