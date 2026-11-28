Here is an EMI calculator for a ₹50 lakh home loan over 20 years with an adjustable interest rate slider.

```weave
@weave 1 id: emi_calc title: "Home Loan EMI"
$principal = 5000000
$rate = 8
$years = 20
root = Card(gap: m) [
  Title("Home Loan EMI", subtitle: "{$principal | inr} over {$years} years", icon: "home"),
  Slider($rate, min: 5, max: 15, step: 0.05, label: "Interest rate", suffix: "%"),
  Segmented($years, options: [10, 15, 20, 30], suffix: " yrs"),
  Stat [
    Metric("Monthly EMI", monthly, format: inr, tone: primary),
    Metric("Total interest", totalInterest, format: inrCompact, tone: tertiary),
    Metric("Total payable", totalPayable, format: inrCompact, tone: neutral)
  ],
  Chart(amortize($principal, $rate / 100, $years), h: m) [
    area(x: "year", y: "principal", tone: primary, stack: true),
    area(x: "year", y: "interest", tone: tertiary, stack: true)
  ]
]
monthly = emi($principal, $rate / 100, $years)
totalPayable = monthly * $years * 12
totalInterest = totalPayable - $principal
on change($years) -> !haptic(tick)
```
