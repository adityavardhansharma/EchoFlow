Here is the grade distribution chart along with the class pass percentage (grades A through D).

```weave
@weave 1 id: data_grades title: "Class Grade Distribution"
root = Card(gap: m) [
  Title("Class Grade Distribution", subtitle: "Passing grades: A, B, C, and D", icon: "school"),
  Stat [
    Metric("Pass rate", passRate, format: pct, tone: success),
    Metric("Passed", passed, format: int, suffix: " / {total}", tone: primary),
    Metric("Failed (F)", failed, format: int, tone: error)
  ],
  BarChart(grades, x: "grade", y: "students", h: m),
  Progress(passRate, kind: linear, label: "Passing share", showValue: true, tone: success)
]
grades = [
  {grade: "A", students: 12},
  {grade: "B", students: 18},
  {grade: "C", students: 9},
  {grade: "D", students: 4},
  {grade: "F", students: 2}
]
total = sum(map(grades, g => g.students))
passed = sum(map(filter(grades, g => g.grade != "F"), g => g.students))
failed = total - passed
passRate = passed / total
```
