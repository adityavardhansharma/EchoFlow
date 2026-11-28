Take this five-question solar system quiz:

```weave
@weave 1 id: solar_quiz title: "Solar system quiz"
$answer = 0
root = Quiz($answer, questions: [
  {question: "Which planet is largest?", options: ["Jupiter", "Saturn", "Earth"], answer: "Jupiter"},
  {question: "Which planet is known as the Red Planet?", options: ["Mars", "Venus", "Mercury"], answer: "Mars"},
  {question: "Which planet has the most prominent ring system?", options: ["Saturn", "Neptune", "Earth"], answer: "Saturn"},
  {question: "What is the star at the centre of our solar system?", options: ["The Sun", "Sirius", "Polaris"], answer: "The Sun"},
  {question: "Which planet is farthest from the Sun?", options: ["Neptune", "Uranus", "Jupiter"], answer: "Neptune"}
])
```
