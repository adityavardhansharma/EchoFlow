There are 45 students; 43 passed (A–D), for a **95.6% pass rate**.

```weave
@weave 1 id: grades title: "Grade distribution"
root = Column(gap: m) [Title("Class results"), BarChart(data, x: "grade", y: "students", h: m), Metric("Pass rate", 43 / 45, format: percent, tone: success), Table(data, cols: ["grade", "students"])]
data = [{grade: "A", students: 12}, {grade: "B", students: 18}, {grade: "C", students: 9}, {grade: "D", students: 4}, {grade: "F", students: 2}]
```
