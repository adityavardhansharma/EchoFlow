Choose a table, then practise the products from 1× through 12×.

```weave
@weave 1 id: tables_practice title: "Multiplication practice"
$table = 7
root = Column(gap: m) [
  Title("Table practice", subtitle: "Pick a number from 1 to 12"),
  Slider($table, min: 1, max: 12, step: 1, label: "Which table?", showValue: true),
  List(items: map(range(1, 13), n => {factor: n, product: $table * n}), render: item => Item(title: "{$table} × {item.factor} = {item.product}"), divider: true)
]
```
