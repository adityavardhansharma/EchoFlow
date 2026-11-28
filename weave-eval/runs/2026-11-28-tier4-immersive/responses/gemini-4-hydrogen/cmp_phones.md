Here is a comparison of the Pixel 9, Galaxy S25, and iPhone 16 in a sortable table and interactive chart.

```weave
@weave 1 id: cmp_phones title: "Phone comparison"
$metric = "Battery (mAh)"
phones = [
  {Phone: "Pixel 9", Price_INR: 79999, Battery_mAh: 4700},
  {Phone: "Galaxy S25", Price_INR: 80999, Battery_mAh: 3900},
  {Phone: "iPhone 16", Price_INR: 79900, Battery_mAh: 3561}
]
root = Card(gap: m, enter: fade) [
  Title("Flagship phone comparison", icon: "phone_android"),
  Table(phones, sort: true),
  Segmented($metric, options: ["Battery (mAh)", "Price (₹)"]),
  when($metric == "Battery (mAh)", BarChart(phones, x: "Phone", y: "Battery_mAh", h: s)),
  when($metric == "Price (₹)", BarChart(phones, x: "Phone", y: "Price_INR", h: s))
]
on change($metric) -> !haptic(tick)
```
