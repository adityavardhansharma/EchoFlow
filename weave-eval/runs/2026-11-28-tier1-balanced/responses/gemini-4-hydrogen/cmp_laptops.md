Here is a sortable comparison of the three laptops by weight and price.

```weave
@weave 1 id: cmp_laptops title: "Laptop Comparison"
root = Card(gap: m) [
  Title("Laptop Comparison", subtitle: "Tap column headers to sort"),
  Stat [
    Metric("Lightest", lightest.weight, format: num(2), suffix: " kg", tone: info),
    Metric("Most Affordable", cheapest.price, format: inr, tone: success)
  ],
  Table(laptops, sort: true, cols: [
    col("Model", "name"),
    col("Weight (kg)", "weight", format: num(2), align: end),
    col("Price", "price", format: inr, align: end)
  ])
]
laptops = [
  {name: "Air 13", weight: 1.24, price: 99900},
  {name: "Zen 14", weight: 1.39, price: 84990},
  {name: "Book 15", weight: 1.60, price: 69999}
]
lightest = first(sortBy(laptops, "weight", desc: false))
cheapest = first(sortBy(laptops, "price", desc: false))
```

- **Air 13** is the lightest at 1.24 kg, though it carries the highest price (₹99,900).
- **Book 15** is the most budget-friendly at ₹69,999, saving ₹29,901 over the Air 13 while adding 0.36 kg.
- **Zen 14** sits right in the middle on both weight (1.39 kg) and price (₹84,990).
