Here is a comparison of ₹1,00,000 invested in a 7% FD versus 12% equity over time—move the slider to see how compounding widens the gap.

```weave
@weave 1 id: cmp_fd_equity title: "FD vs Equity"
$years = 10
principal = 100000
root = Card(gap: m, enter: fade) [
  Title("FD (7%) vs Equity (12%)", subtitle: "{principal | inr} compounded yearly for {$years} yrs", icon: "show_chart"),
  Slider($years, min: 1, max: 30, step: 1, label: "Years", suffix: " yrs", format: int),
  Stat [
    Metric("FD (7%)", fdVal, format: inrCompact, tone: secondary),
    Metric("Equity (12%)", eqVal, format: inrCompact, tone: success),
    Metric("Equity lead", eqVal - fdVal, format: inrCompact, tone: primary)
  ],
  Chart(series, h: m) [
    line(x: "year", y: "fd", tone: secondary),
    line(x: "year", y: "equity", tone: success)
  ]
]
fdVal = principal * pow(1.07, $years)
eqVal = principal * pow(1.12, $years)
series = map(range($years), i => {
  year: i + 1,
  fd: round(principal * pow(1.07, i + 1), 0),
  equity: round(principal * pow(1.12, i + 1), 0)
})
on change($years) -> !haptic(tick)
```
