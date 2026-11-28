Here is the grade distribution chart and pass percentage for your class.

```weave
@weave 1 id: data_grades title: "Class Grade Distribution"
root = Card(gap: m) [
  Title("Class Grade Distribution", subtitle: "Grades A–D count as passing"),
  Stat [
    Metric("Pass Rate", passPct, format: num(1), suffix: "%", tone: success),
    Metric("Passed", passed, format: int, suffix: " / {total}"),
    Metric("Failed (F)", total - passed, format: int, tone: error)
  ],
  BarChart(grades, x: "grade", y: "count", h: m),
  Table(grades, cols: [
    col("Grade", "grade"),
    col("Students", "count", format: int, align: end),
    col("Share (%)", "share", format: num(1), align: end)
  ])
]
raw = [
  {grade: "A", count: 12, pass: true},
  {grade: "B", count: 18, pass: true},
  {grade: "C", count: 9, pass: true},
  {grade: "D", count: 4, pass: true},
  {grade: "F", count: 2, pass: false}
]
total = sum(raw |> map(g => g.count))
passed = sum(raw |> filter(g => g.pass) |> map(g => g.count))
passPct = round(passed * 100 / total, 1)
grades = raw |> map(g => merge(g, {share: round(g.count * 100 / total, 1)}))
```

Out of **45 students**, **43 passed** (grades A through D), giving a pass rate of **95.6%**, with **B** as the most common grade (18 students).
