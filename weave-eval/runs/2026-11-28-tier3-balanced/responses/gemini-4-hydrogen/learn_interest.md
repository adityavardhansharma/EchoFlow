Here is an interactive comparison of simple versus compound interest on ₹10,000 at 10% a year.

```weave
@weave 1 id: learn_interest title: "Simple vs Compound Interest"
$principal = 10000
$rate = 10
$years = 10
root = Card(gap: m) [
  Title("Simple vs Compound Interest", subtitle: "₹10,000 at 10% per year", icon: "show_chart"),
  Slider($years, min: 1, max: 25, step: 1, label: "Years", suffix: " yrs"),
  Stat [
    Metric("Simple total", simpleVal, format: inr, tone: secondary),
    Metric("Compound total", compVal, format: inr, tone: primary),
    Metric("Compounding bonus", compVal - simpleVal, format: inr, tone: success)
  ],
  Chart(series, h: m) [
    line(x: "year", y: "compound", tone: primary, points: true),
    line(x: "year", y: "simple", tone: secondary, dashed: true)
  ],
  Callout("Simple interest adds a flat **₹1,000/year** (10% of initial ₹10,000). Compound interest earns 10% on your growing balance too—earning **{compVal - simpleVal | inr}** extra by year {$years}.", kind: tip)
]
simpleVal = $principal * (1 + ($rate / 100) * $years)
compVal = $principal * pow(1 + $rate / 100, $years)
allYears = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25]
series = map(filter(allYears, y => y <= $years), y => {year: y, simple: round($principal * (1 + ($rate / 100) * y), 0), compound: round($principal * pow(1 + $rate / 100, y), 0)})
on change($years) -> !haptic(tick)
```
