Here is an EMI calculator for a ₹50 lakh home loan over 20 years—drag the interest rate slider to see your monthly payment and total interest.

```weave
@weave 1 id: emi_calc title: "Home loan EMI"
$rate = 8
principal = 5000000
years = 20
root = Card(gap: m, enter: fade) [
  Title("Home loan EMI", subtitle: "{principal | inr} for {years} years", icon: "home"),
  Slider($rate, min: 5, max: 15, step: 0.05, label: "Interest rate", suffix: "%", format: dec(2)),
  Stat [
    Metric("Monthly EMI", monthly, format: inr, tone: primary, size: l),
    Metric("Total interest", totalInterest, format: inrCompact, tone: tertiary)
  ],
  Metric("Total payable", totalPaid, format: inrCompact, tone: secondary),
  Chart(amortize(principal, $rate / 100, years), h: m) [
    area(x: "year", y: "principal", tone: primary, stack: true),
    area(x: "year", y: "interest", tone: tertiary, stack: true)
  ]
]
monthly = emi(principal, $rate / 100, years)
totalPaid = monthly * years * 12
totalInterest = totalPaid - principal
on change($rate) -> !haptic(tick)
```
