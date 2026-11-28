Yearly sales total **₹560 lakh (₹5.6 crore)**.

```weave
@weave 1 id: quarter_sales title: "Quarterly sales"
root = Column(gap: m) [Title("Sales by quarter", subtitle: "₹ lakh"), BarChart(data, x: "quarter", y: "sales", h: m), Metric("Year total", 560, format: num(0), prefix: "₹", suffix: " lakh", tone: primary)]
data = [{quarter: "Q1", sales: 120}, {quarter: "Q2", sales: 150}, {quarter: "Q3", sales: 90}, {quarter: "Q4", sales: 200}]
```
