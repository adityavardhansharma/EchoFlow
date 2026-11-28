Adjust the pre-tax amount; GST is calculated at 18%.
```weave
@weave 1 id: gst title: "GST calculator"
$amount = 1000
root = Card(gap: m) [
  Stepper($amount, min: 0, max: 1000000, step: 100, label: "Amount before tax", format: inr),
  Metric("GST (18%)", $amount * 0.18, format: inr, tone: tertiary),
  Metric("Total including GST", $amount * 1.18, format: inr, size: l)
]
```
