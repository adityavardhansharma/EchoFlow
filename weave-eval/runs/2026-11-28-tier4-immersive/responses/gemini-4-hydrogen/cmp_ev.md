Here is a running-cost comparison between an EV and a petrol car—adjust your monthly driving distance to see the cost difference and annual savings.

```weave
@weave 1 id: cmp_ev title: "EV vs Petrol cost"
$km = 1000
root = Card(gap: m, enter: fade) [
  Title("EV vs Petrol running cost", subtitle: "EV ₹{evPerKm | dec(2)}/km vs Petrol ₹{petrolPerKm | dec(2)}/km", icon: "electric_car"),
  Slider($km, min: 200, max: 4000, step: 100, label: "Monthly distance", suffix: " km", format: int),
  Stat [
    Metric("EV monthly", evCost, format: inr, tone: success, size: l),
    Metric("Petrol monthly", petrolCost, format: inr, tone: error, size: l)
  ],
  Callout("You save {savings | inr}/month ({savings * 12 | inrCompact}/year) with the EV.", kind: success),
  BarChart(chartData, x: "vehicle", y: "monthly", h: s)
]
evPerKm = (15 / 100) * 8
petrolPerKm = 105 / 15
evCost = $km * evPerKm
petrolCost = $km * petrolPerKm
savings = petrolCost - evCost
chartData = [
  {vehicle: "EV", monthly: round(evCost, 0)},
  {vehicle: "Petrol", monthly: round(petrolCost, 0)}
]
on change($km) -> !haptic(tick)
```
