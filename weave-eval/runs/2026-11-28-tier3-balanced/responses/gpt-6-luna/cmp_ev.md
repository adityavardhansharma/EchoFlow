Set monthly distance to compare estimated energy and fuel costs.

```weave
@weave 1 id: ev_compare title: "EV vs petrol running cost"
$km = 1000
root = Card(gap: m) [
  Title("EV vs petrol", subtitle: "Running cost estimate per month"),
  Slider($km, min: 0, max: 5000, step: 100, label: "Distance driven", suffix: "km/month"),
  Stat [
    Metric("EV · 15 kWh/100 km at ₹8/kWh", $km * 0.15 * 8, format: inr, tone: primary),
    Metric("Petrol · 15 km/L at ₹105/L", $km / 15 * 105, format: inr, tone: tertiary),
    Metric("Estimated monthly savings with EV", $km / 15 * 105 - $km * 0.15 * 8, format: inr, tone: success)
  ]
]
```
