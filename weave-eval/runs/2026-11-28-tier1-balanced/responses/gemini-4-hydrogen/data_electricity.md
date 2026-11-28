Here is your 6-month electricity usage along with the total cost at ₹7 per unit.

```weave
@weave 1 id: data_electricity title: "Electricity Usage & Cost"
root = Card(gap: m) [
  Title("Electricity Usage (Jan–Jun)", subtitle: "Calculated at ₹{rate} per unit"),
  Stat [
    Metric("Total Units", totalUnits, format: int, suffix: " units"),
    Metric("Total Cost", totalCost, format: inr, tone: primary),
    Metric("Monthly Avg", avgCost, format: inr)
  ],
  BarChart(usage, x: "month", y: "units", h: m),
  Table(usage, cols: [
    col("Month", "month"),
    col("Units", "units", format: int, align: end),
    col("Cost", "cost", format: inr, align: end)
  ])
]
rate = 7
raw = [
  {month: "Jan", units: 220},
  {month: "Feb", units: 190},
  {month: "Mar", units: 210},
  {month: "Apr", units: 280},
  {month: "May", units: 350},
  {month: "Jun", units: 400}
]
usage = raw |> map(r => merge(r, {cost: r.units * rate}))
totalUnits = sum(usage |> map(r => r.units))
totalCost = sum(usage |> map(r => r.cost))
avgCost = round(totalCost / len(usage), 0)
```

Across the 6 months you used **1,650 units**, which comes to **₹11,550** total at ₹7 per unit (climbing sharply from April to June).
