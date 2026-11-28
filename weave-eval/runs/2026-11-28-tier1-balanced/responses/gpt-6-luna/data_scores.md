Here’s the view.

```weave
@weave 1 id: data_scores title: "Exam scores"
root = Card(gap: m) [Title("Exam scores"), BarChart(rows, x: "subject", y: "score", h: m), Table(rows, cols: [col("Subject", "subject"), col("Score", "score")]), Metric("Average", avg(map(rows, r => r.score)), format: dec(1))]
rows = [{subject: "Maths", score: 88}, {subject: "Physics", score: 76}, {subject: "Chemistry", score: 81}, {subject: "English", score: 92}, {subject: "Computer Science", score: 95}]
```