At ₹7 per unit, the 1,650 units used across these six months would cost **₹11,550**.

```weave
@weave 1 id: electricity title: "Electricity use"
root = Card(gap: m) [
  Title("Monthly electricity use", subtitle: "Rate: ₹7 per unit"),
  BarChart(months, x: "month", y: "units", h: m),
  Metric("Total units", sum(map(months, m => m.units)), format: int),
  Metric("Total cost", sum(map(months, m => m.units)) * 7, format: inr)
]
months = [
  {month: "Jan", units: 220}, {month: "Feb", units: 190}, {month: "Mar", units: 210},
  {month: "Apr", units: 280}, {month: "May", units: 350}, {month: "Jun", units: 400}
]
```
