Here is a trip fuel cost calculator—adjust the distance to see how much petrol you will need and what the trip will cost.

```weave
@weave 1 id: fuel_calc title: "Trip fuel cost"
$distance = 350
mileage = 15
petrolPrice = 105
root = Card(gap: m, enter: fade) [
  Title("Trip fuel cost", subtitle: "{mileage} km/L at {petrolPrice | inr}/L", icon: "local_gas_station"),
  Slider($distance, min: 20, max: 1500, step: 10, label: "Distance", suffix: " km", format: int),
  Stat [
    Metric("Total fuel cost", cost, format: inr, tone: primary, size: l),
    Metric("Petrol needed", litres, format: dec(1), suffix: " L", tone: secondary)
  ],
  Metric("Running cost", costPerKm, format: inr, suffix: "/km", tone: muted)
]
litres = $distance / mileage
cost = litres * petrolPrice
costPerKm = petrolPrice / mileage
on change($distance) -> !haptic(tick)
```
