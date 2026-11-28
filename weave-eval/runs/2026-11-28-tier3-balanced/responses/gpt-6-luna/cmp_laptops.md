Compare the three laptops by price and weight.

```weave
@weave 1 id: laptop_compare title: "Laptop comparison"
root = Table([
  {model: "Air 13", weight: 1.24, price: 99900},
  {model: "Zen 14", weight: 1.39, price: 84990},
  {model: "Book 15", weight: 1.6, price: 69999}
], columns: [col("Model", "model"), col("Weight (kg)", "weight"), col("Price", "price")], sort: true)
```
