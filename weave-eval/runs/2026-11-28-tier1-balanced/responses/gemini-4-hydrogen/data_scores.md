Here are your exam scores plotted alongside a table and your overall average.

```weave
@weave 1 id: data_scores title: "Exam Scores"
root = Card(gap: m) [
  Title("Exam Scores", subtitle: "Out of 100 across 5 subjects"),
  Stat [
    Metric("Average Score", avgScore, format: num(1), suffix: " / 100", tone: primary),
    Metric("Highest", top.score, format: int, suffix: " ({top.subject})", tone: success),
    Metric("Lowest", low.score, format: int, suffix: " ({low.subject})", tone: warning)
  ],
  BarChart(scores, x: "subject", y: "score", h: m),
  Table(scores, cols: [
    col("Subject", "subject"),
    col("Score", "score", format: int, align: end),
    col("Vs. Avg", "diff", format: signed, align: end)
  ])
]
raw = [
  {subject: "Maths", score: 88},
  {subject: "Physics", score: 76},
  {subject: "Chemistry", score: 81},
  {subject: "English", score: 92},
  {subject: "Comp. Sci", score: 95}
]
avgScore = round(avg(raw |> map(s => s.score)), 1)
scores = raw |> map(s => merge(s, {diff: round(s.score - avgScore, 1)}))
top = first(sortBy(scores, "score", desc: true))
low = first(sortBy(scores, "score", desc: false))
```

Your average across the five subjects is **86.4**, led by **Computer Science (95)** and **English (92)**, with Physics (76) offering the biggest room to improve.
