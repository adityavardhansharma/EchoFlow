Monthly costs side by side.
```weave
@weave 1 id: cities title: "City costs"
root = Card(gap: m) [
  Table([{city: "Bengaluru", rent: 28000, food: 12000, transport: 4000, total: 44000}, {city: "Pune", rent: 20000, food: 10000, transport: 3000, total: 33000}, {city: "Hyderabad", rent: 18000, food: 10000, transport: 3500, total: 31500}], cols: [col("City", "city"), col("Rent", "rent"), col("Food", "food"), col("Transport", "transport"), col("Total", "total")], sort: true)
]
```
