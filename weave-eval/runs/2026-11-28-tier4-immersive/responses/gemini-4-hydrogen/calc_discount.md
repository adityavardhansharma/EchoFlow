Here is a shopping discount calculator starting at ₹2,499 with 30% off—adjust the price or discount rate to see your final price and savings.

```weave
@weave 1 id: discount_calc title: "Discount calculator"
$price = 2499
$discount = 30
root = Card(gap: m, enter: fade) [
  Title("Discount calculator", subtitle: "{$price | inr} with {$discount}% off", icon: "local_offer"),
  Slider($price, min: 100, max: 10000, step: 50, label: "Original price", format: inr),
  Stepper($price, min: 0, max: 100000, step: 1, label: "Fine-tune price", format: inr),
  Segmented($discount, options: [10, 20, 30, 40, 50], suffix: "%"),
  Stat [
    Metric("Final price", finalPrice, format: inr, tone: primary, size: l),
    Metric("You save", saved, format: inr, tone: success, size: l)
  ],
  Progress(finalPrice / max(1, $price), label: "Final price share ({100 - $discount}% of MRP)", tone: primary)
]
saved = $price * $discount / 100
finalPrice = $price - saved
on change($discount) -> !haptic(tick)
```
