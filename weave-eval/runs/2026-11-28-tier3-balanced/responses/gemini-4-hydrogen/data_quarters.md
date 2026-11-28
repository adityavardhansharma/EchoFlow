Here is a bar chart of your quarterly sales along with the yearly total.

```weave
@weave 1 id: data_quarters title: "Quarterly Sales"
root = Card(gap: m) [
  Title("Quarterly Sales", subtitle: "Figures in ₹ lakh", icon: "bar_chart"),
  Stat [
    Metric("Yearly total", totalSales, format: int, prefix: "₹", suffix: " L", tone: primary),
    Metric("Quarterly avg", totalSales / 4, format: dec(1), prefix: "₹", suffix: " L", tone: secondary),
    Metric("Best quarter", "Q4 (₹200 L)", tone: success)
  ],
  BarChart(quarters, x: "quarter", y: "sales_lakh", h: m)
]
quarters = [
  {quarter: "Q1", sales_lakh: 120},
  {quarter: "Q2", sales_lakh: 150},
  {quarter: "Q3", sales_lakh: 90},
  {quarter: "Q4", sales_lakh: 200}
]
totalSales = sum(map(quarters, q => q.sales_lakh))
```
