Here is a 4-question quiz on key milestones of India's freedom struggle.

```weave
@weave 1 id: learn_freedom title: "India's freedom struggle"
$quiz = {}
questions = [
  {q: "In which year did the Quit India Movement begin?", options: ["1930", "1942", "1920", "1947"], answer: 1, explain: "Mahatma Gandhi launched the Quit India Movement in August 1942."},
  {q: "Who led the 1930 Salt March to Dandi?", options: ["Sardar Patel", "Subhas Chandra Bose", "Mahatma Gandhi", "Jawaharlal Nehru"], answer: 2, explain: "Mahatma Gandhi marched 240 miles from Sabarmati Ashram to Dandi."},
  {q: "Who founded the Indian National Army (Azad Hind Fauj) leadership in 1943?", options: ["Bhagat Singh", "Subhas Chandra Bose", "Lala Lajpat Rai", "Bal Gangadhar Tilak"], answer: 1, explain: "Netaji Subhas Chandra Bose reorganised and led the INA in 1943."},
  {q: "When did India gain independence?", options: ["15 August 1947", "26 January 1950", "15 August 1945", "2 October 1947"], answer: 0, explain: "India became independent on 15 August 1947."}
]
root = Card(gap: m, enter: fade) [
  Title("India's freedom struggle", subtitle: "4-question history quiz", icon: "history_edu"),
  Quiz($quiz, questions: questions, onDone: !confetti)
]
```
