Simple interest grows in a straight line on your original ₹10,000, while compound interest earns interest on previous interest—move the slider to watch the curve pull away over time.

```weave
@weave 1 id: learn_interest title: "Simple vs compound interest"
$years = 10
principal = 10000
rate = 0.10
root = Card(gap: m, enter: fade) [
  Title("Simple vs compound interest", subtitle: "{principal | inr} at 10% p.a.", icon: "school"),
  Slider($years, min: 1, max: 30, step: 1, label: "Years", suffix: " yrs", format: int),
  Stat [
    Metric("Simple total", simpleVal, format: inr, tone: secondary),
    Metric("Compound total", compVal, format: inr, tone: primary),
    Metric("Bonus interest", compVal - simpleVal, format: inr, tone: success)
  ],
  Chart(series, h: m) [
    line(x: "year", y: "simple", tone: secondary),
    line(x: "year", y: "compound", tone: primary)
  ],
  Callout("Simple adds ₹1,000 every year. Compound adds 10% of the growing balance—earning {compVal - simpleVal | inr} extra by year {$years}.", kind: tip)
]
simpleVal = principal * (1 + rate * $years)
compVal = principal * pow(1 + rate, $years)
series = map(range($years), i => {
  year: i + 1,
  simple: round(principal * (1 + rate * (i + 1)), 0),
  compound: round(principal * pow(1 + rate, i + 1), 0)
})
on change($years) -> !haptic(tick)
```
