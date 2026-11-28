Try these three photosynthesis questions:

```weave
@weave 1 id: photo_quiz title: "Photosynthesis quiz"
$answer = 0
root = Quiz($answer, questions: [
  {question: "Which pigment captures light?", options: ["Chlorophyll", "Hemoglobin", "Melanin"], answer: "Chlorophyll"},
  {question: "Which gas do plants take in?", options: ["Oxygen", "Carbon dioxide", "Nitrogen"], answer: "Carbon dioxide"},
  {question: "What sugar does photosynthesis make?", options: ["Glucose", "Lactose", "Fructose"], answer: "Glucose"}
])
```
