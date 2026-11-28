Adjust the interest rate to estimate your monthly payment.

```weave
@weave 1 id: emi_calc title: "Home loan EMI"
$rate = 8
root = Card(gap: m) [
  Title("Home loan EMI", subtitle: "₹50 lakh over 20 years"),
  Slider($rate, min: 1, max: 20, step: 0.1, label: "Annual interest rate", suffix: "%"),
  Stat [
    Metric("Monthly EMI", emi(5000000, $rate / 100, 20), format: inr, tone: primary),
    Metric("Total interest", emi(5000000, $rate / 100, 20) * 240 - 5000000, format: inrCompact, tone: tertiary)
  ]
]
```
