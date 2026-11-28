Here is a fill-in-the-blanks quiz on the capitals of five Indian states.

```weave
@weave 1 id: learn_capitals title: "Indian State Capitals"
$a0 = ""
$a1 = ""
$a2 = ""
$a3 = ""
$a4 = ""
$checked = false
root = Card(gap: m) [
  Title("Fill in the Capitals", subtitle: "Name the capital of each Indian state", icon: "map"),
  fieldRow("Maharashtra", $a0, "Mumbai"),
  fieldRow("Rajasthan", $a1, "Jaipur"),
  fieldRow("Tamil Nadu", $a2, "Chennai"),
  fieldRow("West Bengal", $a3, "Kolkata"),
  fieldRow("Gujarat", $a4, "Gandhinagar"),
  Row(gap: s) [
    Button("Check answers", icon: "check", onTap: [!set($checked, true), !if(score == 5, [!confetti, !haptic(confirm)], !haptic(click))]),
    Button("Reset", variant: outlined, onTap: [!set($a0, ""), !set($a1, ""), !set($a2, ""), !set($a3, ""), !set($a4, ""), !set($checked, false)])
  ],
  when($checked, Callout("You got **{score} out of 5** right.", kind: score >= 4 ? success : info))
]
fn isRight(ans, target) = replace(lower(ans), " ", "") == lower(target)
fn fieldRow(state, val, ans) = Column(gap: xs) [
  TextField(val, label: "Capital of {state}", placeholder: "Type city name"),
  when($checked, Text(isRight(val, ans) ? "Correct: {ans}" : "Answer: {ans}", style: labelSmall, tone: isRight(val, ans) ? success : error))
]
score = (isRight($a0, "Mumbai") ? 1 : 0) + (isRight($a1, "Jaipur") ? 1 : 0) + (isRight($a2, "Chennai") ? 1 : 0) + (isRight($a3, "Kolkata") ? 1 : 0) + (isRight($a4, "Gandhinagar") ? 1 : 0)
```
