Tick off each step as you go; your completed count updates automatically.

```weave
@weave 1 id: morning_check title: "Morning routine"
$water = false
$wash = false
$move = false
$breakfast = false
$plan = false
$start = false
root = Column(gap: m) [
  Metric("Done", ($water ? 1 : 0) + ($wash ? 1 : 0) + ($move ? 1 : 0) + ($breakfast ? 1 : 0) + ($plan ? 1 : 0) + ($start ? 1 : 0), suffix: " / 6", tone: primary),
  Check($water, label: "Drink a glass of water"), Check($wash, label: "Wash up and get dressed"),
  Check($move, label: "Stretch or move for a few minutes"), Check($breakfast, label: "Have breakfast"),
  Check($plan, label: "Review today’s priorities"), Check($start, label: "Begin the first task")
]
```
