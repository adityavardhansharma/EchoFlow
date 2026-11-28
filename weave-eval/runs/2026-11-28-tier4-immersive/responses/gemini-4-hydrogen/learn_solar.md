Here is a 5-question quiz to test what you know about our solar system.

```weave
@weave 1 id: learn_solar title: "Solar system quiz"
$quiz = {}
questions = [
  {q: "Which planet is closest to the Sun?", options: ["Venus", "Mercury", "Mars", "Earth"], answer: 1, explain: "Mercury orbits closest to the Sun at about 58 million km."},
  {q: "Which is the largest planet in our solar system?", options: ["Saturn", "Neptune", "Jupiter", "Uranus"], answer: 2, explain: "Jupiter is more massive than all the other planets combined."},
  {q: "Which planet is known for the hottest surface temperature due to a runaway greenhouse effect?", options: ["Mercury", "Venus", "Mars", "Jupiter"], answer: 1, explain: "Venus's thick CO₂ atmosphere traps heat, reaching ~465 °C."},
  {q: "Between which two planets does the main asteroid belt lie?", options: ["Earth and Mars", "Mars and Jupiter", "Jupiter and Saturn", "Venus and Earth"], answer: 1, explain: "The main asteroid belt orbits between Mars and Jupiter."},
  {q: "Which planet has the most prominent ring system?", options: ["Uranus", "Neptune", "Jupiter", "Saturn"], answer: 3, explain: "Saturn's bright rings are made mostly of ice and rock particles."}
]
root = Card(gap: m, enter: fade) [
  Title("Solar system quiz", subtitle: "5 astronomy questions", icon: "public"),
  Quiz($quiz, questions: questions, onDone: !confetti)
]
```
