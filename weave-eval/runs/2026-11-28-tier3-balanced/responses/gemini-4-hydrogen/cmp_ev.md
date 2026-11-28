Here is a monthly running cost comparison between an EV and a petrol car.

```weave
@weave 1 id: cmp_ev title: "EV vs Petrol Cost"
$km = 1000
root = Card(gap: m) [
  Title("EV vs Petrol Running Cost", subtitle: "EV: 15 kWh/100 km @ ₹8/kWh · Petrol: 15 km/L @ ₹105/L", icon: "electric_car"),
  Slider($km, min: 100, max: 4000, step: 100, label: "Monthly distance", suffix: " km"),
  Stat [
    Metric("EV monthly", evCost, format: inr, tone: success),
    Metric("Petrol monthly", petrolCost, format: inr, tone: tertiary),
    Metric("Monthly savings", savings, format: inr, tone: primary)
  ],
  BarChart(bars, x: "type", y: "cost", h: m),
  Text("Over 1 year ({$km * 12} km), the EV saves **{savings * 12 | inr}** in fuel/charging.", style: bodySmall, tone: muted)
]
evCost = ($km / 100) * 15 * 8
petrolCost = ($km / 15) * 105
savings = petrolCost - evCost
bars = [
  {type: "EV (₹1.20/km)", cost: evCost},
  {type: "Petrol (₹7.00/km)", cost: petrolCost}
]
on change($km) -> !haptic(tick)
```
