Your average score is **86.4**.

```weave
@weave 1 id: exam_scores title: "Exam scores"
data = [{subject: "Maths", score: 88}, {subject: "Physics", score: 76}, {subject: "Chemistry", score: 81}, {subject: "English", score: 92}, {subject: "Computer Science", score: 95}]
root = Column(gap: m) [
  Title("Exam scores", subtitle: "By subject"),
  BarChart(data, x: "subject", y: "score", h: m),
  Table(data, cols: [col("Subject", "subject"), col("Score", "score")]),
  Metric("Average", avg(map(data, d => d.score)), format: num(1))
]
```
