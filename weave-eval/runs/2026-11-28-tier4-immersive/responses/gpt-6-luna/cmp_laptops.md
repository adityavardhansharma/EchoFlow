Compare weight and listed price; tap a column header to sort.
```weave
@weave 1 id: laptops title: "Laptop comparison"
root = Card(gap: m) [Table([{model: "Air 13", weight: 1.24, price: 99900}, {model: "Zen 14", weight: 1.39, price: 84990}, {model: "Book 15", weight: 1.6, price: 69999}], cols: [col("Model", "model"), col("Weight (kg)", "weight"), col("Price", "price")], sort: true)]
```
