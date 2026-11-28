Change the price to see your savings and final amount.

```weave
@weave 1 id: discount_calc title: "Discount calculator"
$price = 2499
$discount = 30
root = Card(gap: m) [
  Title("Shopping discount", subtitle: "Calculate your final price"),
  NumberField($price, label: "Original price", prefix: "₹", min: 0),
  Slider($discount, min: 0, max: 100, step: 1, label: "Discount", suffix: "%"),
  Stat [
    Metric("You save", $price * $discount / 100, format: inr, tone: success),
    Metric("Final price", $price * (1 - $discount / 100), format: inr, tone: primary)
  ]
]
```
