Change the price to update your savings and final price.
```weave
@weave 1 id: discount title: "Discount calculator"
$price = 2499
root = Card(gap: m) [
  Stepper($price, min: 0, max: 100000, step: 100, label: "Price", format: inr),
  Metric("You save", $price * 0.30, format: inr, tone: success),
  Metric("Final price", $price * 0.70, format: inr, size: l)
]
```
