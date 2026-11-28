Here is an interactive multiplication tables tool where you can pick any table from 1 to 12 to view or practise.

```weave
@weave 1 id: learn_tables title: "Multiplication Tables"
$table = 7
$mode = "quiz"
$mult = 4
$guess = 28
$checked = false
$score = 0
$tries = 0
root = Card(gap: m) [
  Title("Times Table: {$table}", subtitle: "Tables 1 to 12", icon: "calculate"),
  Slider($table, min: 1, max: 12, step: 1, label: "Choose table"),
  Segmented($mode, options: ["quiz", "study"], labels: ["Practise", "View table"]),
  when($mode == "quiz", quizView),
  when($mode == "study", List(nums, render: n => Item("{$table} × {n}", trail: Text("{$table * n}", style: titleMedium, tone: primary))))
]
quizView = Column(gap: m) [
  Stat [
    Metric("Score", "{$score} / {$tries}", tone: primary),
    Metric("Question", "{$table} × {$mult}", tone: secondary)
  ],
  Stepper($guess, min: 1, max: 144, step: 1, label: "Your answer"),
  when($checked, Callout($guess == answer ? "Correct! {$table} × {$mult} = {answer}" : "Not quite — {$table} × {$mult} = **{answer}**", kind: $guess == answer ? success : error)),
  Row(gap: s) [
    Button("Check", disabled: $checked, onTap: [!set($checked, true), !inc($tries, by: 1), !if($guess == answer, [!inc($score, by: 1), !haptic(confirm)], !haptic(reject))]),
    Button("Next question", variant: tonal, onTap: [!set($mult, ($mult * 7 + 3) % 12 + 1), !set($checked, false), !haptic(tick)])
  ]
]
nums = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]
answer = $table * $mult
on change($table) -> [!set($checked, false), !haptic(tick)]
```
