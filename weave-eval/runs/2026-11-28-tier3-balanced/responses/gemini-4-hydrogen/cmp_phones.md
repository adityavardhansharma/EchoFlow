Here is a table and chart comparing the Pixel 9, Galaxy S25, and iPhone 16.

```weave
@weave 1 id: cmp_phones title: "Phone Comparison"
$chartBy = "battery_mAh"
root = Card(gap: m) [
  Title("Phone Comparison", subtitle: "Price and battery capacity", icon: "phone_android"),
  Table(phones, sort: true),
  Segmented($chartBy, options: ["battery_mAh", "price_inr"], labels: ["Battery (mAh)", "Price (₹)"]),
  BarChart(phones, x: "phone", y: $chartBy, h: m)
]
phones = [
  {phone: "Pixel 9", price_inr: 79999, battery_mAh: 4700},
  {phone: "Galaxy S25", price_inr: 80999, battery_mAh: 3900},
  {phone: "iPhone 16", price_inr: 79900, battery_mAh: 3561}
]
on change($chartBy) -> !haptic(tick)
```
