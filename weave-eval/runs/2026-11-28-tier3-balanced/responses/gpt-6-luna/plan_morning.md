Use this six-step checklist and watch your completed count update as you go.

```weave
@weave 1 id: morning_checklist title: "Morning routine"
$a = false
$b = false
$c = false
$d = false
$e = false
$f = false
root = Column(gap: m) [
  Title("Start the day", subtitle: "{done} of 6 complete"),
  Check($a, label: "Drink a glass of water"),
  Check($b, label: "Wash up and get dressed"),
  Check($c, label: "Make the bed"),
  Check($d, label: "Eat a nourishing breakfast"),
  Check($e, label: "Review today’s priorities"),
  Check($f, label: "Do a few minutes of movement"),
  Progress(done / 6, label: "Completed", showValue: true)
]
done = count([$a, $b, $c, $d, $e, $f], x => x)
```
