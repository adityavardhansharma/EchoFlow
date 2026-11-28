Adjust the rate to see your monthly payment and total interest.
```weave
@weave 1 id: emi title: "Home loan EMI"
$rate = 8
root = Card(gap: m) [
  Metric("Loan amount", 5000000, format: inr),
  Metric("Monthly EMI", emi(5000000, $rate / 100, 20), format: inr, size: l),
  Metric("Total interest", emi(5000000, $rate / 100, 20) * 240 - 5000000, format: inr),
  Slider($rate, min: 5, max: 14, step: 0.1, label: "Annual interest rate", suffix: "%")
]
```
