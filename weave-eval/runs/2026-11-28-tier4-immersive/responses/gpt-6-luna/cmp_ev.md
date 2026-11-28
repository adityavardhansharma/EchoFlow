Compare estimated energy and fuel costs for your monthly driving.
```weave
@weave 1 id: ev title: "EV vs petrol"
$km = 1000
root = Card(gap: m) [
  Slider($km, min: 100, max: 5000, step: 100, label: "Monthly distance", suffix: " km"),
  Table([{vehicle: "EV", usage: $km * 0.15, cost: $km * 0.15 * 8}, {vehicle: "Petrol", usage: $km / 15, cost: $km / 15 * 105}], cols: [col("Vehicle", "vehicle"), col("Energy (kWh) / fuel (L)", "usage"), col("Monthly cost", "cost")], sort: false),
  Text("Excludes purchase price, maintenance and other charges.", tone: secondary)
]
```
