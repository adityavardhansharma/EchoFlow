Here is a 10-question quiz on the chemical symbols of the first 10 elements of the periodic table.

```weave
@weave 1 id: learn_elements title: "First 10 Elements Quiz"
$q = 0
$picked = ""
$checked = false
$score = 0
$done = false
root = Card(gap: m) [
  Title("Periodic Table Symbols", subtitle: "First 10 elements", icon: "science"),
  when(not $done, quizBody),
  when($done, summaryBody)
]
quizBody = Column(gap: m) [
  Progress(($q + 1) / 10, kind: linear, label: "Question {$q + 1} of 10", tone: primary),
  Text("What is the chemical symbol for **{cur.name}** (atomic number {cur.num})?", style: titleMedium),
  Radio($picked, options: cur.choices, disabled: $checked),
  when($checked, Callout(isCorrect ? "Correct! {cur.name} is **{cur.symbol}**." : "Not quite — {cur.name} has symbol **{cur.symbol}**.", kind: isCorrect ? success : error)),
  when(not $checked, Button("Check answer", disabled: $picked == "", onTap: [!set($checked, true), !if(isCorrect, [!inc($score, by: 1), !haptic(confirm)], !haptic(reject))])),
  when($checked, Button($q < 9 ? "Next element" : "See results", onTap: !if($q < 9, [!inc($q, by: 1), !set($picked, ""), !set($checked, false)], [!set($done, true), !if($score >= 8, !confetti, !haptic(click))])))
]
summaryBody = Column(gap: m) [
  Metric("Final score", "{$score} / 10", tone: $score >= 8 ? success : primary),
  Progress($score / 10, kind: linear, showValue: true, tone: $score >= 8 ? success : primary),
  Button("Quiz again", icon: "refresh", onTap: [!set($q, 0), !set($picked, ""), !set($checked, false), !set($score, 0), !set($done, false)])
]
questions = [
  {id: 0, num: 1, name: "Hydrogen", symbol: "H", choices: ["H", "Hy", "He", "Hg"]},
  {id: 1, num: 2, name: "Helium", symbol: "He", choices: ["H", "He", "Hl", "Hm"]},
  {id: 2, num: 3, name: "Lithium", symbol: "Li", choices: ["L", "Lt", "Li", "Lm"]},
  {id: 3, num: 4, name: "Beryllium", symbol: "Be", choices: ["B", "Be", "Br", "By"]},
  {id: 4, num: 5, name: "Boron", symbol: "B", choices: ["B", "Bo", "Br", "Bn"]},
  {id: 5, num: 6, name: "Carbon", symbol: "C", choices: ["Ca", "Cb", "C", "Cr"]},
  {id: 6, num: 7, name: "Nitrogen", symbol: "N", choices: ["N", "Ni", "Nt", "Ng"]},
  {id: 7, num: 8, name: "Oxygen", symbol: "O", choices: ["Ox", "O", "Og", "Oy"]},
  {id: 8, num: 9, name: "Fluorine", symbol: "F", choices: ["Fl", "F", "Fr", "Fu"]},
  {id: 9, num: 10, name: "Neon", symbol: "Ne", choices: ["N", "No", "Ne", "Nn"]}
]
cur = find(questions, x => x.id == $q)
isCorrect = $picked == cur.symbol
```
