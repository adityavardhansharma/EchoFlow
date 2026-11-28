Here is a table and chart comparing the three phones on price and battery capacity.

```weave
@weave 1 id: cmp_phones title: "Phone Comparison"
root = Card(gap: m) [
  Title("Phone Comparison", subtitle: "Battery capacity (mAh) and launch price"),
  Stat [
    Metric("Biggest Battery", topBattery.battery, format: int, suffix: " mAh", tone: success),
    Metric("Lowest Price", cheapest.price, format: inr, tone: primary)
  ],
  BarChart(phones, x: "name", y: "battery", h: m),
  Table(phones, cols: [
    col("Phone", "name"),
    col("Price", "price", format: inr, align: end),
    col("Battery (mAh)", "battery", format: int, align: end)
  ])
]
phones = [
  {name: "Pixel 9", price: 79999, battery: 4700},
  {name: "Galaxy S25", price: 80999, battery: 3900},
  {name: "iPhone 16", price: 79900, battery: 3561}
]
topBattery = first(sortBy(phones, "battery", desc: true))
cheapest = first(sortBy(phones, "price", desc: false))
```

All three sit within ~₹1,100 of each other in price, while the **Pixel 9** leads noticeably on battery capacity at **4,700 mAh** (about 21% larger than the Galaxy S25 and 32% larger than the iPhone 16).
