Here is a trip fuel cost calculator with adjustable distance, mileage, and petrol price.

```weave
@weave 1 id: fuel_calc title: "Trip Fuel Cost"
$distance = 350
$mileage = 15
$petrolPrice = 105
root = Card(gap: m) [
  Title("Trip Fuel Cost", subtitle: "Estimate fuel needed and trip expense", icon: "local_gas_station"),
  Slider($distance, min: 10, max: 2000, step: 10, label: "Distance", suffix: " km"),
  Slider($mileage, min: 5, max: 35, step: 0.5, label: "Mileage", suffix: " km/L"),
  Slider($petrolPrice, min: 70, max: 140, step: 1, label: "Petrol price", format: inr),
  Stat [
    Metric("Fuel cost", totalCost, format: inr, tone: primary),
    Metric("Fuel needed", litresNeeded, format: dec(1), suffix: " L", tone: secondary),
    Metric("Cost per km", costPerKm, format: num(2), prefix: "₹", tone: neutral)
  ],
  Text("Round trip ({$distance * 2} km) would cost **{totalCost * 2 | inr}**.", style: bodySmall, tone: muted)
]
litresNeeded = $distance / $mileage
totalCost = litresNeeded * $petrolPrice
costPerKm = $petrolPrice / $mileage
on change($distance) -> !haptic(tick)
```
