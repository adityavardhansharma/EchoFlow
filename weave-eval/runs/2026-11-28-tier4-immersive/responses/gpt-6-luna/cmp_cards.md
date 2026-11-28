Compare monthly rewards at your usual spend.
```weave
@weave 1 id: cards title: "Credit card rewards"
$spend = 25000
root = Column(gap: m) [
  Slider($spend, min: 0, max: 100000, step: 1000, label: "Monthly spend", format: inr),
  Table([{card: "A", cashback: $spend * 0.01}, {card: "B", cashback: min($spend * 0.02, 500)}, {card: "C", cashback: $spend * 0.015}], cols: [col("Card", "card"), col("Monthly cashback", "cashback")], sort: false)
]
```
