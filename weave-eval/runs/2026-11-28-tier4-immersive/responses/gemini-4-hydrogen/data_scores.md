Here are your exam scores visualised in a chart and sortable table, along with your overall average.

```weave
@weave 1 id: exam_scores title: "Exam scores"
scores = [
  {Subject: "Maths", Score: 88},
  {Subject: "Physics", Score: 76},
  {Subject: "Chemistry", Score: 81},
  {Subject: "English", Score: 92},
  {Subject: "Computer Sci", Score: 95}
]
root = Card(gap: m, enter: fade) [
  Title("Exam performance", icon: "grade"),
  Stat [
    Metric("Average", avgScore, format: dec(1), suffix: "%", tone: primary, size: l),
    Metric("Highest", maxOf(map(scores, s => s.Score)), format: int, suffix: "%", tone: success),
    Metric("Lowest", minOf(map(scores, s => s.Score)), format: int, suffix: "%", tone: warning)
  ],
  BarChart(scores, x: "Subject", y: "Score", h: m),
  Table(scores, sort: true)
]
avgScore = avg(map(scores, s => s.Score))
```
