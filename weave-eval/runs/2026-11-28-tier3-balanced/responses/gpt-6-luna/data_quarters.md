Yearly sales total **₹560 lakh (₹5.6 crore)**.

```weave
@weave 1 id: quarterly_sales title: "Quarterly sales"
data = [{quarter: "Q1", sales: 120}, {quarter: "Q2", sales: 150}, {quarter: "Q3", sales: 90}, {quarter: "Q4", sales: 200}]
root = Column(gap: m) [
  Title("Quarterly sales", subtitle: "₹ lakh"),
  BarChart(data, x: "quarter", y: "sales", h: m),
  Metric("Yearly total", sum(map(data, d => d.sales)), suffix: " lakh")
]
```
