Here is an interactive 6-step morning routine checklist that tracks how many steps you have completed.

```weave
@weave 1 id: plan_morning title: "Morning Routine"
$s0 = false
$s1 = false
$s2 = false
$s3 = false
$s4 = false
$s5 = false
root = Card(gap: m) [
  Title("Morning Routine", subtitle: "6 steps to start your day", icon: "wb_twilight"),
  Stat [
    Metric("Completed", "{doneCount} / 6", tone: doneCount == 6 ? success : primary),
    Metric("Remaining", 6 - doneCount, format: int, tone: neutral)
  ],
  Progress(doneCount / 6, kind: linear, showValue: true, tone: doneCount == 6 ? success : primary),
  Check($s0, label: "Drink a full glass of water"),
  Check($s1, label: "Make the bed"),
  Check($s2, label: "10 minutes of stretching or light movement"),
  Check($s3, label: "Shower and get dressed"),
  Check($s4, label: "Eat a balanced breakfast"),
  Check($s5, label: "Review top 3 priorities for today"),
  when(doneCount == 6, Callout("All 6 steps done—great start to your morning!", kind: success)),
  Button("Reset checklist", variant: outlined, icon: "refresh", onTap: [!set($s0, false), !set($s1, false), !set($s2, false), !set($s3, false), !set($s4, false), !set($s5, false)])
]
doneCount = ($s0 ? 1 : 0) + ($s1 ? 1 : 0) + ($s2 ? 1 : 0) + ($s3 ? 1 : 0) + ($s4 ? 1 : 0) + ($s5 ? 1 : 0)
on change(doneCount) -> !if(doneCount == 6, [!confetti, !haptic(confirm)], !haptic(tick))
```
