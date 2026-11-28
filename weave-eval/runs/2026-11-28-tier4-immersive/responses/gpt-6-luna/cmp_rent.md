Totals over ten years using a 5% annual rent increase.
```weave
@weave 1 id: rentbuy title: "Rent vs buy"
fn rentTotal = sum(map(range(0, 10), y => 30000 * 12 * pow(1.05, y)))
root = Card(gap: m) [
  Stat [Metric("Rent paid", rentTotal, format: inr, size: l), Metric("Loan EMIs", 55000 * 12 * 10, format: inr, size: l)],
  Text("Rent assumes a 5% increase each year, applied at the start of each year. Loan EMI stays fixed; this compares cash paid only.", tone: secondary)
]
```
