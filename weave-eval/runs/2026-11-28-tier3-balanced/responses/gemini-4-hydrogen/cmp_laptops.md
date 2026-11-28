Here is a sortable comparison table of the three laptops.

```weave
@weave 1 id: cmp_laptops title: "Laptop Comparison"
root = Card(gap: m) [
  Title("Laptop Comparison", subtitle: "Tap any column header to sort", icon: "laptop_mac"),
  Table(laptops, sort: true),
  Stat [
    Metric("Lightest", "Air 13 (1.24 kg)", tone: secondary),
    Metric("Most affordable", "Book 15 (₹69,999)", tone: primary)
  ]
]
laptops = [
  {model: "Air 13", weight_kg: 1.24, price_inr: 99900},
  {model: "Zen 14", weight_kg: 1.39, price_inr: 84990},
  {model: "Book 15", weight_kg: 1.60, price_inr: 69999}
]
```
