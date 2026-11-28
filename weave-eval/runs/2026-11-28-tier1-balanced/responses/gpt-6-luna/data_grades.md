There are 45 students; 43 received A–D, so the pass rate is **95.6%**.

```weave
@weave 1 id: grade_distribution title: "Class grades"
root = Card(gap: m) [
  Title("Grade distribution", subtitle: "A–D count as passing"),
  BarChart(grades, x: "grade", y: "students", h: m),
  Metric("Pass rate", sum(map(filter(grades, g => g.grade != "F"), g => g.students)) / sum(map(grades, g => g.students)), format: percent)
]
grades = [
  {grade: "A", students: 12}, {grade: "B", students: 18}, {grade: "C", students: 9},
  {grade: "D", students: 4}, {grade: "F", students: 2}
]
```
