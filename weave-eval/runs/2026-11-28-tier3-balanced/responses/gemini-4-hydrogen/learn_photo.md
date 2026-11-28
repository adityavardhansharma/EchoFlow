Here is a 3-question quiz on photosynthesis.

```weave
@weave 1 id: learn_photo title: "Photosynthesis Quiz"
$q = 0
$picked = ""
$checked = false
$score = 0
$done = false
root = Card(gap: m) [
  Title("Photosynthesis Quiz", subtitle: "How plants turn light into food", icon: "eco"),
  when(not $done, quizBody),
  when($done, summaryBody)
]
quizBody = Column(gap: m) [
  Progress(($q + 1) / 3, kind: linear, label: "Question {$q + 1} of 3", tone: primary),
  Text(cur.prompt, style: titleMedium),
  Radio($picked, options: cur.choices, disabled: $checked),
  when($checked, Callout(isCorrect ? "Correct! {cur.fact}" : "Answer: **{cur.answer}**. {cur.fact}", kind: isCorrect ? success : error)),
  when(not $checked, Button("Check answer", disabled: $picked == "", onTap: [!set($checked, true), !if(isCorrect, [!inc($score, by: 1), !haptic(confirm)], !haptic(reject))])),
  when($checked, Button($q < 2 ? "Next question" : "See results", onTap: !if($q < 2, [!inc($q, by: 1), !set($picked, ""), !set($checked, false)], [!set($done, true), !if($score == 3, !confetti, !haptic(click))])))
]
summaryBody = Column(gap: m) [
  Metric("Your score", "{$score} / 3", tone: $score == 3 ? success : primary),
  Progress($score / 3, kind: linear, showValue: true, tone: $score == 3 ? success : primary),
  Button("Try again", icon: "refresh", onTap: [!set($q, 0), !set($picked, ""), !set($checked, false), !set($score, 0), !set($done, false)])
]
questions = [
  {id: 0, prompt: "Which pigment captures light energy inside plant cells?", answer: "Chlorophyll", choices: ["Hemoglobin", "Chlorophyll", "Melanin", "Keratin"], fact: "Chlorophyll sits in chloroplasts and absorbs red and blue light while reflecting green."},
  {id: 1, prompt: "Which gas do plants release as a byproduct of photosynthesis?", answer: "Oxygen", choices: ["Carbon dioxide", "Nitrogen", "Oxygen", "Methane"], fact: "Splitting water molecules in the light-dependent reactions releases oxygen gas."},
  {id: 2, prompt: "Through which tiny leaf pores does carbon dioxide enter the leaf?", answer: "Stomata", choices: ["Stomata", "Xylem", "Phloem", "Vacuoles"], fact: "Guard cells open and close stomata to balance CO₂ intake with water loss."}
]
cur = find(questions, x => x.id == $q)
isCorrect = $picked == cur.answer
```
