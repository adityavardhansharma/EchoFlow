Choose a table, then practise its multiples from 1 to 12:

```weave
@weave 1 id: times_table title: "Multiplication practice"
$table = 7
$n = 1
root = Column(gap: m) [
  Slider($table, min: 1, max: 12, step: 1, label: "Choose table", showValue: true),
  Slider($n, min: 1, max: 12, step: 1, label: "Multiplier", showValue: true),
  Card [Title("{$table} × {$n}"), Metric("Answer", $table * $n, format: int, tone: primary)],
  Text("{$table} times table: {$table}, {$table * 2}, {$table * 3}, {$table * 4}, {$table * 5}, {$table * 6}, {$table * 7}, {$table * 8}, {$table * 9}, {$table * 10}, {$table * 11}, {$table * 12}")
]
```
