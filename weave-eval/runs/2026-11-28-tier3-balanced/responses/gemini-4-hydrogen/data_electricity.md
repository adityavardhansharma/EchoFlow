Here is a chart of your monthly electricity usage along with the total cost at ₹7 per unit.

```weave
@weave 1 id: data_electricity title: "Electricity Usage & Cost"
$rate = 7
root = Card(gap: m) [
  Title("Electricity Usage (Jan–Jun)", subtitle: "Monthly units and estimated bill", icon: "bolt"),
  Slider($rate, min: 3, max: 15, step: 0.5, label: "Rate per unit", format: num(2), prefix: "₹"),
  BarChart(usage, x: "month", y: "units", h: m),
  Stat [
    Metric("Total units", totalUnits, format: int, suffix: " kWh", tone: secondary),
    Metric("Total cost", totalCost, format: inr, tone: primary),
    Metric("Monthly avg", totalCost / len(usage), format: inr, tone: neutral)
  ]
]
usage = [
  {month: "Jan", units: 220},
  {month: "Feb", units: 190},
  {month: "Mar", units: 210},
  {month: "Apr", units: 280},
  {month: "May", units: 350},
  {month: "Jun", units: 400}
]
totalUnits = sum(map(usage, u => u.units))
totalCost = totalUnits * $rate
on change($rate) -> !haptic(tick)
```
