Simple interest adds the same ₹1,000 each year. Compound interest earns interest on the accumulated balance, so it grows faster over time. Adjust the years to compare.

```weave
@weave 1 id: interest_compare title: "Interest comparison"
$years = 5
root = Column(gap: m) [
  Text("Starting principal: ₹10,000 · Annual rate: 10%"),
  Slider($years, min: 1, max: 30, step: 1, label: "Years", suffix: " years"),
  Stat [
    Metric("Simple interest", 10000 * 0.10 * $years, format: inr),
    Metric("Simple total", 10000 * (1 + 0.10 * $years), format: inr)
  ],
  Metric("Compound total", 10000 * pow(1.10, $years), format: inr)
]
```
