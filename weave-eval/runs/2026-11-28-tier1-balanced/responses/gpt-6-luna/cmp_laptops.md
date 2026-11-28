Here’s the comparison.

```weave
@weave 1 id: cmp_laptops title: "Laptop comparison"
root = Card(gap: m) [
  Title("Laptop comparison"),
  Table(rows, cols: [col("Laptop", "name"), col("Weight (kg)", "weight"), col("Price", "price", format: inr)])
]
rows = [{name: "Air 13", weight: 1.24, price: 99900}, {name: "Zen 14", weight: 1.39, price: 84990}, {name: "Book 15", weight: 1.6, price: 69999}]
```