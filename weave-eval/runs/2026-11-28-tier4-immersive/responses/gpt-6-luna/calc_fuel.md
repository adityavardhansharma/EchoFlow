Change the trip distance to estimate petrol cost.
```weave
@weave 1 id: fuel title: "Trip fuel cost"
$distance = 350
root = Card(gap: m) [
  Slider($distance, min: 10, max: 2000, step: 10, label: "Distance", suffix: " km"),
  Metric("Fuel needed", $distance / 15, format: dec(1), suffix: " L"),
  Metric("Estimated cost", $distance / 15 * 105, format: inr, size: l),
  Text("Based on 15 km/L and petrol at ₹105/L.", tone: secondary)
]
```
