Take this four-question quiz on India’s freedom struggle.

```weave
@weave 1 id: freedom_quiz title: "Freedom struggle"
root = Column(gap: m) [Title("India’s freedom struggle"), Quiz($answer, questions: [{q: "In which year did the First War of Independence begin?", options: ["1757", "1857", "1942"], answer: "1857"}, {q: "Who led the Dandi March?", options: ["Mahatma Gandhi", "Subhas Chandra Bose", "Bhagat Singh"], answer: "Mahatma Gandhi"}, {q: "In which year was the Quit India Movement launched?", options: ["1920", "1930", "1942"], answer: "1942"}, {q: "When did India become independent?", options: ["15 August 1947", "26 January 1950", "2 October 1947"], answer: "15 August 1947"}], onDone: !confetti)]
$answer = 0
```
