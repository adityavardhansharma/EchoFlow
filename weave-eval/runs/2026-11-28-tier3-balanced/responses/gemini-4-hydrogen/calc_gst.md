Here is an interactive GST calculator starting at ₹1,000 and 18% GST.

```weave
@weave 1 id: gst_calc title: "GST Calculator"
$amount = 1000
$gstRate = 18
root = Card(gap: m) [
  Title("GST Calculator", subtitle: "Exclusive of tax", icon: "receipt_long"),
  Slider($amount, min: 100, max: 50000, step: 100, label: "Amount before tax", format: inr),
  Segmented($gstRate, options: [5, 12, 18, 28], suffix: "%"),
  Stat [
    Metric("GST ({$gstRate}%)", gstAmount, format: inr, tone: tertiary),
    Metric("Total amount", totalAmount, format: inr, tone: primary)
  ],
  Row(justify: between) [
    Text("CGST ({$gstRate / 2}%): {gstAmount / 2 | inr}", style: bodySmall, tone: muted),
    Text("SGST ({$gstRate / 2}%): {gstAmount / 2 | inr}", style: bodySmall, tone: muted)
  ]
]
gstAmount = $amount * $gstRate / 100
totalAmount = $amount + gstAmount
on change($gstRate) -> !haptic(tick)
```
