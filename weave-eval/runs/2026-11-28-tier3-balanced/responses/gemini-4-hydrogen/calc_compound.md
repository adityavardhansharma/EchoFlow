Here is an interactive compound interest calculator for ₹1,00,000 at 7% compounded yearly.

```weave
@weave 1 id: compound_calc title: "Compound Interest"
$principal = 100000
$rate = 7
$years = 10
root = Card(gap: m) [
  Title("Compound Interest", subtitle: "Compounded annually", icon: "savings"),
  Slider($years, min: 1, max: 30, step: 1, label: "Investment period", suffix: " yrs"),
  Slider($rate, min: 1, max: 20, step: 0.5, label: "Annual interest rate", suffix: "%"),
  Slider($principal, min: 10000, max: 1000000, step: 10000, label: "Principal", format: inrCompact),
  Stat [
    Metric("Maturity value", maturity, format: inr, tone: primary),
    Metric("Interest earned", interest, format: inr, tone: success)
  ],
  Progress(interest / maturity, kind: linear, label: "Interest share of final value", showValue: true, tone: success),
  Row(justify: between) [
    Text("Invested: {$principal | inr}", style: bodySmall, tone: muted),
    Text("Growth: {round(maturity / $principal, 2)}x", style: labelMedium, tone: primary)
  ]
]
maturity = $principal * pow(1 + $rate / 100, $years)
interest = maturity - $principal
on change($years) -> !haptic(tick)
```
