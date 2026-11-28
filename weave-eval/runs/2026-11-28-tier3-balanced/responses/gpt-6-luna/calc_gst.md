Change the pre-tax amount to calculate GST and the total.

```weave
@weave 1 id: gst_calc title: "GST calculator"
$amount = 1000
root = Card(gap: m) [
  Title("GST calculator", subtitle: "GST rate: 18%"),
  NumberField($amount, label: "Amount before tax", prefix: "₹", min: 0),
  Stat [
    Metric("GST amount", $amount * 0.18, format: inr, tone: tertiary),
    Metric("Total including GST", $amount * 1.18, format: inr, tone: primary)
  ]
]
```
