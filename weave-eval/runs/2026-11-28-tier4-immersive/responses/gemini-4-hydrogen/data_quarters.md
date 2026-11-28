Here is your quarterly sales breakdown in lakh rupees along with the yearly total and quarterly average.

```weave
@weave 1 id: quarterly_sales title: "Quarterly sales"
quarters = [
  {quarter: "Q1", lakhs: 120},
  {quarter: "Q2", lakhs: 150},
  {quarter: "Q3", lakhs: 90},
  {quarter: "Q4", lakhs: 200}
]
root = Card(gap: m, enter: fade) [
  Title("Quarterly sales (₹ lakhs)", icon: "bar_chart"),
  Stat [
    Metric("Yearly total", total, format: int, prefix: "₹", suffix: " L", tone: primary, size: l),
    Metric("Quarterly avg", total / 4, format: dec(1), prefix: "₹", suffix: " L", tone: secondary),
    Metric("Peak (Q4)", maxOf(map(quarters, q => q.lakhs)), format: int, prefix: "₹", suffix: " L", tone: success)
  ],
  BarChart(quarters, x: "quarter", y: "lakhs", h: m)
]
total = sum(map(quarters, q => q.lakhs))
```
