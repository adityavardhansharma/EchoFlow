Here is a shopping discount calculator where you can adjust the price and discount percentage to see your final cost and savings.

```weave
@weave 1 id: discount_calc title: "Discount Calculator"
$price = 2499
$discount = 30
root = Card(gap: m) [
  Title("Discount Calculator", subtitle: "See final price and savings", icon: "sell"),
  Slider($price, min: 100, max: 15000, step: 1, label: "Original price", format: inr),
  Slider($discount, min: 0, max: 90, step: 1, label: "Discount", suffix: "%"),
  Stat [
    Metric("Final price", finalPrice, format: inr, tone: primary),
    Metric("You save", savings, format: inr, tone: success)
  ],
  Progress($discount / 100, kind: linear, label: "Discount applied", showValue: true, tone: success),
  Text("You pay **{round(100 - $discount, 0)}%** of the original {$price | inr} tag.", style: bodySmall, tone: muted)
]
savings = $price * $discount / 100
finalPrice = $price - savings
on change($discount) -> !haptic(tick)
```
