Let’s see what you know about photosynthesis.

```weave
@weave 1 id: photo_quiz title: "Photosynthesis quiz"
$q1 = ""
$q2 = ""
$q3 = ""
root = Column(gap: m) [
  Title("Photosynthesis", subtitle: "Three quick questions"),
  Card [Text("1. Which gas do plants take in during photosynthesis?"), Radio($q1, options: ["Oxygen", "Carbon dioxide", "Nitrogen"])],
  Card [Text("2. What pigment captures light energy?"), Radio($q2, options: ["Chlorophyll", "Melanin", "Keratin"])],
  Card [Text("3. What sugar do plants make?"), Radio($q3, options: ["Glucose", "Lactose", "Fructose"])],
  Text("Answers: carbon dioxide, chlorophyll, and glucose. Plants use light and water too.", tone: secondary)
]
```
