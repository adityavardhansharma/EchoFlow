Here is a 4-question quiz on India's freedom struggle.

```weave
@weave 1 id: learn_freedom title: "India's Freedom Struggle Quiz"
$q = 0
$picked = ""
$checked = false
$score = 0
$done = false
root = Card(gap: m) [
  Title("India's Freedom Struggle", subtitle: "4-question history quiz", icon: "history_edu"),
  when(not $done, quizBody),
  when($done, summaryBody)
]
quizBody = Column(gap: m) [
  Progress(($q + 1) / 4, kind: linear, label: "Question {$q + 1} of 4", tone: primary),
  Text(cur.prompt, style: titleMedium),
  Radio($picked, options: cur.choices, disabled: $checked),
  when($checked, Callout(isCorrect ? "Correct! {cur.fact}" : "Answer: **{cur.answer}**. {cur.fact}", kind: isCorrect ? success : error)),
  when(not $checked, Button("Check answer", disabled: $picked == "", onTap: [!set($checked, true), !if(isCorrect, [!inc($score, by: 1), !haptic(confirm)], !haptic(reject))])),
  when($checked, Button($q < 3 ? "Next question" : "See results", onTap: !if($q < 3, [!inc($q, by: 1), !set($picked, ""), !set($checked, false)], [!set($done, true), !if($score >= 3, !confetti, !haptic(click))])))
]
summaryBody = Column(gap: m) [
  Metric("Your score", "{$score} / 4", tone: $score >= 3 ? success : primary),
  Progress($score / 4, kind: linear, showValue: true, tone: $score >= 3 ? success : primary),
  Button("Try again", icon: "refresh", onTap: [!set($q, 0), !set($picked, ""), !set($checked, false), !set($score, 0), !set($done, false)])
]
questions = [
  {id: 0, prompt: "In which year did Mahatma Gandhi lead the Salt March (Dandi March)?", answer: "1930", choices: ["1920", "1930", "1942", "1947"], fact: "The 24-day march began on 12 March 1930 from Sabarmati Ashram to Dandi."},
  {id: 1, prompt: "Who gave the slogan 'Do or Die' during the Quit India Movement in 1942?", answer: "Mahatma Gandhi", choices: ["Subhas Chandra Bose", "Bhagat Singh", "Mahatma Gandhi", "Jawaharlal Nehru"], fact: "Gandhi issued the call on 8 August 1942 at Gowalia Tank Maidan in Bombay."},
  {id: 2, prompt: "Where did the Revolt of 1857 first break out on 10 May 1857?", answer: "Meerut", choices: ["Delhi", "Kanpur", "Jhansi", "Meerut"], fact: "Sepoys in Meerut rose up and marched to Delhi the following day."},
  {id: 3, prompt: "Who founded the Indian National Army (Azad Hind Fauj) in 1942 before Subhas Chandra Bose took command?", answer: "Rash Behari Bose & Mohan Singh", choices: ["Lala Lajpat Rai", "Rash Behari Bose & Mohan Singh", "Bal Gangadhar Tilak", "Dadabhai Naoroji"], fact: "Captain Mohan Singh and Rash Behari Bose organized the INA in 1942, which Netaji revitalized in 1943."}
]
cur = find(questions, x => x.id == $q)
isCorrect = $picked == cur.answer
```
