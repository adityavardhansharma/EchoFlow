Here are your exam scores presented in a chart and a sortable table with your overall average.

```weave
@weave 1 id: data_scores title: "Exam Scores"
root = Card(gap: m) [
  Title("Exam Scores", subtitle: "Performance across 5 subjects", icon: "grading"),
  Stat [
    Metric("Average score", avgScore, format: dec(1), suffix: "%", tone: primary),
    Metric("Highest", maxScore, format: int, suffix: "%", tone: success),
    Metric("Lowest", minScore, format: int, suffix: "%", tone: neutral)
  ],
  BarChart(scores, x: "subject", y: "score", h: m),
  Table(scores, sort: true)
]
scores = [
  {subject: "Maths", score: 88},
  {subject: "Physics", score: 76},
  {subject: "Chemistry", score: 81},
  {subject: "English", score: 92},
  {subject: "Comp Sci", score: 95}
]
vals = map(scores, s => s.score)
avgScore = avg(vals)
maxScore = maxOf(vals)
minScore = minOf(vals)
```
