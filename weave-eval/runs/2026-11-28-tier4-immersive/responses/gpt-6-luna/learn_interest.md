Simple interest is calculated only on the original principal. Compound interest earns interest on the principal plus previously earned interest. For ₹10,000 at 10% per year, compare the totals as you change the years:

```weave
@weave 1 id: interest_compare title: "Simple vs compound interest"
$years = 5
root = Column(gap: m) [
  Title("₹10,000 at 10% per year"),
  Slider($years, min: 1, max: 20, step: 1, label: "Years", suffix: " years", showValue: true),
  Stat [Metric("Simple interest total", 10000 * (1 + 0.10 * $years), format: inr, tone: secondary), Metric("Compound total", 10000 * pow(1.10, $years), format: inr, tone: primary)],
  Text("Simple: principal × (1 + rate × years). Compound: principal × (1 + rate)^years.")
]
```
