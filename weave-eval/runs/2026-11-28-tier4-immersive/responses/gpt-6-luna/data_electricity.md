At ₹7 per unit, 1,650 units would cost **₹11,550**.

```weave
@weave 1 id: electricity title: "Electricity use"
root = Column(gap: m) [
  Title("Monthly consumption", subtitle: "Units used"),
  BarChart(data, x: "month", y: "units", h: m),
  Stat [Metric("Total units", 1650, format: int), Metric("Cost at ₹7/unit", 11550, format: inr, tone: primary)],
  Table(data, cols: ["month", "units"])
]
data = [{month: "Jan", units: 220}, {month: "Feb", units: 190}, {month: "Mar", units: 210}, {month: "Apr", units: 280}, {month: "May", units: 350}, {month: "Jun", units: 400}]
```
