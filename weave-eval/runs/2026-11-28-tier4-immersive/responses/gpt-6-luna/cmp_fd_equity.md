Explore how the same principal grows under these assumed annual returns.
```weave
@weave 1 id: fdequity title: "FD vs equity"
$years = 10
root = Card(gap: m) [
  Slider($years, min: 1, max: 30, step: 1, label: "Years"),
  Stat [Metric("FD at 7%", 100000 * pow(1.07, $years), format: inr), Metric("Equity at 12%", 100000 * pow(1.12, $years), format: inr)],
  Chart([{type: "FD", amount: 100000 * pow(1.07, $years)}, {type: "Equity", amount: 100000 * pow(1.12, $years)}]) [bar(x: "type", y: "amount", labels: true)]
]
```
