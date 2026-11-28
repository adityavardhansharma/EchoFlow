Roll two dice and add their values:

```weave
@weave 1 id: two_dice title: "Two dice"
$roll = 0
root = Column(gap: m, align: center) [
  Dice($roll, count: 2, sides: 6),
  Metric("Total", sum($roll), format: int, tone: primary, size: l),
  Text("Possible totals: 2–12")
]
```
