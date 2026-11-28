Here is a quick 3-question quiz to test how photosynthesis works.

```weave
@weave 1 id: learn_photo title: "Photosynthesis quiz"
$quiz = {}
questions = [
  {q: "Which pigment absorbs light energy in plant cells?", options: ["Haemoglobin", "Chlorophyll", "Melanin", "Keratin"], answer: 1, explain: "Chlorophyll in chloroplasts captures sunlight and gives plants their green colour."},
  {q: "Which gas do plants take in during photosynthesis?", options: ["Oxygen", "Nitrogen", "Carbon dioxide", "Hydrogen"], answer: 2, explain: "Plants absorb CO₂ through stomata and combine it with water to make glucose."},
  {q: "What are the two main outputs of photosynthesis?", options: ["Glucose and oxygen", "CO₂ and water", "Starch and nitrogen", "Salt and oxygen"], answer: 0, explain: "6CO₂ + 6H₂O + light → C₆H₁₂O₆ (glucose) + 6O₂ (oxygen)."}
]
root = Card(gap: m, enter: fade) [
  Title("Photosynthesis", subtitle: "3-question biology quiz", icon: "eco"),
  Quiz($quiz, questions: questions, onDone: !confetti)
]
```
