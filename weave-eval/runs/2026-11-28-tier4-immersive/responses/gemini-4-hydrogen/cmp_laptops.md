Here is a sortable comparison of the three laptops by weight and price, along with a quick view of the trade-off.

```weave
@weave 1 id: cmp_laptops title: "Laptop comparison"
laptops = [
  {Laptop: "Air 13", Weight_kg: 1.24, Price_INR: 99900},
  {Laptop: "Zen 14", Weight_kg: 1.39, Price_INR: 84990},
  {Laptop: "Book 15", Weight_kg: 1.60, Price_INR: 69999}
]
root = Card(gap: m, enter: fade) [
  Title("Laptop comparison", subtitle: "Tap column headers to sort", icon: "laptop_mac"),
  Table(laptops, sort: true),
  Stat [
    Metric("Lightest", 1.24, suffix: " kg (Air 13)", format: dec(2), tone: primary),
    Metric("Lowest price", 69999, format: inr, tone: success)
  ],
  BarChart(laptops, x: "Laptop", y: "Price_INR", h: s)
]
```
