Here is a 5-question quiz about the solar system.

```weave
@weave 1 id: learn_solar title: "Solar System Quiz"
$q = 0
$picked = ""
$checked = false
$score = 0
$done = false
root = Card(gap: m) [
  Title("Solar System Quiz", subtitle: "5 questions on planets and moons", icon: "public"),
  when(not $done, quizBody),
  when($done, summaryBody)
]
quizBody = Column(gap: m) [
  Progress(($q + 1) / 5, kind: linear, label: "Question {$q + 1} of 5", tone: primary),
  Text(cur.prompt, style: titleMedium),
  Radio($picked, options: cur.choices, disabled: $checked),
  when($checked, Callout(isCorrect ? "Correct! {cur.fact}" : "Answer: **{cur.answer}**. {cur.fact}", kind: isCorrect ? success : error)),
  when(not $checked, Button("Check answer", disabled: $picked == "", onTap: [!set($checked, true), !if(isCorrect, [!inc($score, by: 1), !haptic(confirm)], !haptic(reject))])),
  when($checked, Button($q < 4 ? "Next question" : "See results", onTap: !if($q < 4, [!inc($q, by: 1), !set($picked, ""), !set($checked, false)], [!set($done, true), !if($score >= 4, !confetti, !haptic(click))])))
]
summaryBody = Column(gap: m) [
  Metric("Final score", "{$score} / 5", tone: $score >= 4 ? success : primary),
  Progress($score / 5, kind: linear, showValue: true, tone: $score >= 4 ? success : primary),
  Button("Play again", icon: "refresh", onTap: [!set($q, 0), !set($picked, ""), !set($checked, false), !set($score, 0), !set($done, false)])
]
questions = [
  {id: 0, prompt: "Which planet has the highest average surface temperature in our solar system?", answer: "Venus", choices: ["Mercury", "Venus", "Mars", "Jupiter"], fact: "Venus's dense CO₂ atmosphere traps heat via a runaway greenhouse effect (~465 °C)."},
  {id: 1, prompt: "Which is the largest planet in the solar system?", answer: "Jupiter", choices: ["Saturn", "Uranus", "Jupiter", "Neptune"], fact: "Jupiter's diameter is about 11 times Earth's."},
  {id: 2, prompt: "Which planet is famous for the Great Red Spot, a giant storm?", answer: "Jupiter", choices: ["Mars", "Jupiter", "Saturn", "Neptune"], fact: "The Great Red Spot is an anticyclonic storm larger than Earth."},
  {id: 3, prompt: "Which planet takes only about 88 Earth days to orbit the Sun?", answer: "Mercury", choices: ["Mercury", "Venus", "Mars", "Pluto"], fact: "Mercury is the closest planet to the Sun and moves fastest in its orbit."},
  {id: 4, prompt: "Which planet has the most prominent ring system made mostly of water ice?", answer: "Saturn", choices: ["Uranus", "Neptune", "Jupiter", "Saturn"], fact: "Saturn's bright rings span hundreds of thousands of kilometres across."}
]
cur = find(questions, x => x.id == $q)
isCorrect = $picked == cur.answer
```
