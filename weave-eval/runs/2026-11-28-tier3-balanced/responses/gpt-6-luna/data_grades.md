43 of 45 students passed (grades A–D), so the pass rate is **95.6%**.

```weave
@weave 1 id: grades title: "Grade distribution"
data = [{grade: "A", count: 12}, {grade: "B", count: 18}, {grade: "C", count: 9}, {grade: "D", count: 4}, {grade: "F", count: 2}]
root = Column(gap: m) [
  Title("Class grades", subtitle: "45 students"),
  BarChart(data, x: "grade", y: "count", h: m),
  Metric("Pass rate (A–D)", 43 / 45, format: percent)
]
```
