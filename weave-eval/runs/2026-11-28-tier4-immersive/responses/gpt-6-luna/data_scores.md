Your average score is **86.4**.

```weave
@weave 1 id: exam_scores title: "Exam scores"
root = Column(gap: m) [Title("Scores by subject"), BarChart(data, x: "subject", y: "score", h: m), Table(data, cols: ["subject", "score"]), Metric("Average", 86.4, format: dec(1), tone: primary)]
data = [{subject: "Maths", score: 88}, {subject: "Physics", score: 76}, {subject: "Chemistry", score: 81}, {subject: "English", score: 92}, {subject: "Computer Science", score: 95}]
```
