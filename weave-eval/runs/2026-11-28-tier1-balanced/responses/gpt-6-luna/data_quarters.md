Here’s the view.

```weave
@weave 1 id: data_quarters title: "Quarterly sales"
root = Card(gap: m) [Title("Quarterly sales"), BarChart(rows, x: "quarter", y: "sales", h: m), Metric("Year total (₹ lakh)", sum(map(rows, r => r.sales)), format: int)]
rows = [{quarter: "Q1", sales: 120}, {quarter: "Q2", sales: 150}, {quarter: "Q3", sales: 90}, {quarter: "Q4", sales: 200}]
```