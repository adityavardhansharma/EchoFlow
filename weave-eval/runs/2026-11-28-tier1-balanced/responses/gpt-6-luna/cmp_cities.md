Here’s the comparison.

```weave
@weave 1 id: cmp_cities title: "Monthly city costs"
root = Card(gap: m) [
  Title("Monthly city costs"),
  Table(rows, cols: [col("City", "city"), col("Rent", "rent", format: inr), col("Food", "food", format: inr), col("Transport", "transport", format: inr), col("Total", "total", format: inr)])
]
rows = [{city: "Bengaluru", rent: 28000, food: 12000, transport: 4000, total: 44000}, {city: "Pune", rent: 20000, food: 10000, transport: 3000, total: 33000}, {city: "Hyderabad", rent: 18000, food: 10000, transport: 3500, total: 31500}]
```