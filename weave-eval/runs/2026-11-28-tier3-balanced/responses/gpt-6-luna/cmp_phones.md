Here’s a side-by-side view of the prices and battery capacities you provided.

```weave
@weave 1 id: phone_compare title: "Phone comparison"
$phones = [
  {model: "Pixel 9", price: 79999, battery: 4700},
  {model: "Galaxy S25", price: 80999, battery: 3900},
  {model: "iPhone 16", price: 79900, battery: 3561}
]
root = Column(gap: m) [
  Table($phones, columns: [col("Phone", "model"), col("Price", "price"), col("Battery (mAh)", "battery")]),
  Chart($phones, h: m) [bar(x: "model", y: "battery", tone: primary, labels: true)]
]
```
