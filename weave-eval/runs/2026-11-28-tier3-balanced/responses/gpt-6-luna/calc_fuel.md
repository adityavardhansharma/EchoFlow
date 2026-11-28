Change the trip distance to estimate fuel use and cost.

```weave
@weave 1 id: fuel_calc title: "Trip fuel cost"
$distance = 350
root = Card(gap: m) [
  Title("Trip fuel cost", subtitle: "Mileage 15 km/L · Petrol ₹105/L"),
  NumberField($distance, label: "Distance", suffix: "km", min: 0),
  Stat [
    Metric("Fuel needed", $distance / 15, format: num(1), tone: tertiary),
    Metric("Estimated fuel cost", $distance / 15 * 105, format: inr, tone: primary)
  ]
]
```
