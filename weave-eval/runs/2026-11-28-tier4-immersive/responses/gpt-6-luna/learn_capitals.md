Fill in the blanks: match each Indian state to its capital.

```weave
@weave 1 id: capitals_quiz title: "State capitals"
root = Column(gap: m) [Title("Name the capitals"), Text("Complete all five to check your recall."), Blanks($answers, text: "Rajasthan: ____\nMaharashtra: ____\nGujarat: ____\nAssam: ____\nKerala: ____")]
$answers = ""
```
