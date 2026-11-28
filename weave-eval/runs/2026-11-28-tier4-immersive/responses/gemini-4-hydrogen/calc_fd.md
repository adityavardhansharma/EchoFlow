Here is a fixed deposit calculator for ₹5,00,000 at 6.5% p.a. compounded quarterly—use the slider to check the maturity value for any tenure.

```weave
@weave 1 id: fd_calc title: "Fixed deposit"
$years = 5
principal = 500000
rate = 6.5
root = Card(gap: m, enter: fade) [
  Title("Fixed deposit", subtitle: "{principal | inr} at {rate}% p.a. (quarterly)", icon: "savings"),
  Slider($years, min: 1, max: 20, step: 1, label: "Tenure", suffix: " yrs", format: int),
  Stat [
    Metric("Maturity amount", maturity, format: inr, tone: primary, size: l),
    Metric("Interest earned", interest, format: inrCompact, tone: success)
  ],
  Chart(yearlyGrowth, h: m) [
    area(x: "year", y: "principal", tone: primary, stack: true),
    area(x: "year", y: "interest", tone: success, stack: true)
  ]
]
maturity = principal * pow(1 + (rate / 100) / 4, 4 * $years)
interest = maturity - principal
yearlyGrowth = map(range($years), i => {
  year: i + 1,
  principal: principal,
  interest: round(principal * pow(1 + (rate / 100) / 4, 4 * (i + 1)) - principal, 0)
})
on change($years) -> !haptic(tick)
```
