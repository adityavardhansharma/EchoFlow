Here is a GST calculator starting at ₹1,000 before tax and 18% GST—adjust the base amount or switch slabs to see the tax breakdown and total.

```weave
@weave 1 id: gst_calc title: "GST calculator"
$amount = 1000
$rate = 18
root = Card(gap: m, enter: fade) [
  Title("GST calculator", subtitle: "{$amount | inr} + {$rate}% GST", icon: "receipt_long"),
  Slider($amount, min: 100, max: 50000, step: 100, label: "Amount before tax", format: inr),
  Segmented($rate, options: [5, 12, 18, 28], suffix: "%"),
  Stat [
    Metric("Total amount", total, format: inr, tone: primary, size: l),
    Metric("GST ({$rate}%)", tax, format: inr, tone: tertiary)
  ],
  Stat [
    Metric("CGST ({$rate / 2 | dec(1)}%)", tax / 2, format: inr, tone: secondary, size: s),
    Metric("SGST ({$rate / 2 | dec(1)}%)", tax / 2, format: inr, tone: secondary, size: s)
  ]
]
tax = $amount * $rate / 100
total = $amount + tax
on change($rate) -> !haptic(tick)
```
