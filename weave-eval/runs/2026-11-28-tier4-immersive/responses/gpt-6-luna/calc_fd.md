Set the term to estimate your quarterly compounded FD maturity.
```weave
@weave 1 id: fd title: "Fixed deposit"
$years = 5
root = Card(gap: m) [
  Metric("Principal", 500000, format: inr),
  Metric("Maturity amount", 500000 * pow(1 + 0.065 / 4, 4 * $years), format: inr, size: l),
  Slider($years, min: 1, max: 10, step: 1, label: "Term", suffix: " years"),
  Text("Estimate assumes a fixed 6.5% annual rate, compounded quarterly.", tone: secondary)
]
```
