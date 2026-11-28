Ready for a five-question solar system quiz? Pick an answer for each.

```weave
@weave 1 id: solar_quiz title: "Solar system quiz"
$a1 = ""
$a2 = ""
$a3 = ""
$a4 = ""
$a5 = ""
root = Column(gap: m) [
  Card [Text("1. Which planet is largest?"), Radio($a1, options: ["Earth", "Jupiter", "Neptune"])],
  Card [Text("2. Which planet is known as the Red Planet?"), Radio($a2, options: ["Mars", "Venus", "Mercury"])],
  Card [Text("3. Which planet is famous for its rings?"), Radio($a3, options: ["Saturn", "Earth", "Mars"])],
  Card [Text("4. Which planet is closest to the Sun?"), Radio($a4, options: ["Venus", "Mercury", "Earth"])],
  Card [Text("5. What is the star at the center of our solar system?"), Radio($a5, options: ["Polaris", "The Sun", "Sirius"])],
  Text("Answers: Jupiter, Mars, Saturn, Mercury, and the Sun.", tone: secondary)
]
```
