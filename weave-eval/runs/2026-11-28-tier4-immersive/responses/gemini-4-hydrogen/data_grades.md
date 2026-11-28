Here is your class grade distribution chart along with the overall pass percentage (grades A through D).

```weave
@weave 1 id: class_grades title: "Class grades"
grades = [
  {grade: "A", count: 12},
  {grade: "B", count: 18},
  {grade: "C", count: 9},
  {grade: "D", count: 4},
  {grade: "F", count: 2}
]
root = Card(gap: m, enter: fade) [
  Title("Class grade distribution", subtitle: "{total} students total", icon: "school"),
  Stat [
    Metric("Pass rate (A–D)", passRate, format: percent, tone: success, size: l),
    Metric("Passed", passed, format: int, suffix: " / {total}", tone: primary),
    Metric("Failed (F)", 2, format: int, tone: error)
  ],
  Progress(passRate, label: "Students passing", showValue: true, tone: success),
  BarChart(grades, x: "grade", y: "count", h: m)
]
total = sum(map(grades, g => g.count))
passed = sum(map(filter(grades, g => g.grade != "F"), g => g.count))
passRate = passed / total
```
