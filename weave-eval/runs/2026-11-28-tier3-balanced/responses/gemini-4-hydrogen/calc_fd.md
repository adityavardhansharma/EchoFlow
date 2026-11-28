Here is a fixed deposit calculator for ₹5,00,000 at 6.5% compounded quarterly.

```weave
@weave 1 id: fd_calc title: "Fixed Deposit Calculator"
$principal = 500000
$rate = 6.5
$years = 5
root = Card(gap: m) [
  Title("Fixed Deposit", subtitle: "{$principal | inr} at {$rate}% p.a. (quarterly)", icon: "account_balance"),
  Slider($years, min: 1, max: 20, step: 1, label: "Tenure", suffix: " yrs"),
  Slider($rate, min: 3, max: 10, step: 0.1, label: "Interest rate", suffix: "%"),
  Stat [
    Metric("Maturity amount", maturity, format: inr, tone: primary),
    Metric("Interest earned", interest, format: inr, tone: success)
  ],
  Progress($principal / maturity, kind: linear, label: "Principal vs interest", showValue: true, tone: primary),
  Row(justify: between) [
    Text("Effective yield: {round(effYield * 100, 2)}% p.a.", style: bodySmall, tone: muted),
    Text("Gain: {round(interest / $principal * 100, 1)}%", style: labelMedium, tone: success)
  ]
]
maturity = $principal * pow(1 + ($rate / 100) / 4, $years * 4)
interest = maturity - $principal
effYield = pow(1 + ($rate / 100) / 4, 4) - 1
on change($years) -> !haptic(tick)
```
