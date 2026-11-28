Here’s the comparison.

```weave
@weave 1 id: cmp_phones title: "Phone comparison"
root = Card(gap: m) [
  Title("Phone comparison"),
  BarChart(rows, x: "name", y: "battery", h: m), Table(rows, cols: [col("Phone", "name"), col("Price", "price", format: inr), col("Battery (mAh)", "battery")])
]
rows = [{name: "Pixel 9", price: 79999, battery: 4700}, {name: "Galaxy S25", price: 80999, battery: 3900}, {name: "iPhone 16", price: 79900, battery: 3561}]
```