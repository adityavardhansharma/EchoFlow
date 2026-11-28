Here is your 6-month electricity usage chart and total cost breakdown—adjust the tariff slider if your slab rate changes.

```weave
@weave 1 id: electricity_usage title: "Electricity usage"
$rate = 7
usage = [
  {month: "Jan", units: 220}, {month: "Feb", units: 190},
  {month: "Mar", units: 210}, {month: "Apr", units: 280},
  {month: "May", units: 350}, {month: "Jun", units: 400}
]
root = Card(gap: m, enter: fade) [
  Title("Electricity consumption", subtitle: "Jan–Jun at ₹{$rate | dec(1)}/unit", icon: "bolt"),
  Slider($rate, min: 4, max: 14, step: 0.5, label: "Tariff rate", prefix: "₹", suffix: "/unit", format: dec(1)),
  Stat [
    Metric("Total units", totalUnits, format: int, suffix: " kWh", tone: secondary),
    Metric("Total cost", totalCost, format: inr, tone: primary, size: l),
    Metric("Monthly avg", totalCost / len(usage), format: inr, tone: muted)
  ],
  BarChart(billed, x: "month", y: "cost", h: m)
]
totalUnits = sum(map(usage, u => u.units))
totalCost = totalUnits * $rate
billed = map(usage, u => {month: u.month, units: u.units, cost: round(u.units * $rate, 0)})
on change($rate) -> !haptic(tick)
```
