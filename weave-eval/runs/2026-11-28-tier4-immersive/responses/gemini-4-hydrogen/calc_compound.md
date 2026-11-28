Here is a compound interest calculator for ₹1,00,000 at 7% p.a. compounded yearly—slide the years to see how your returns grow.

```weave
@weave 1 id: compound_calc title: "Compound interest"
$years = 10
principal = 100000
rate = 7
root = Card(gap: m, enter: fade) [
  Title("Compound interest", subtitle: "{principal | inr} at {rate}% p.a. (yearly)", icon: "trending_up"),
  Slider($years, min: 1, max: 30, step: 1, label: "Duration", suffix: " yrs", format: int),
  Stat [
    Metric("Final amount", maturity, format: inr, tone: primary, size: l),
    Metric("Interest earned", interest, format: inrCompact, tone: tertiary)
  ],
  Progress(interest / maturity, label: "Share of value from interest", showValue: true, tone: tertiary),
  Chart(growthSeries, h: m) [
    area(x: "year", y: "principal", tone: primary, stack: true),
    area(x: "year", y: "interest", tone: tertiary, stack: true)
  ]
]
maturity = principal * pow(1 + rate / 100, $years)
interest = maturity - principal
growthSeries = map(range($years), i => {
  year: i + 1,
  principal: principal,
  interest: round(principal * pow(1 + rate / 100, i + 1) - principal, 0)
})
on change($years) -> !haptic(tick)
```
