Here is your 6-step morning routine checklist—tick each step off as you go and track your progress.

```weave
@weave 1 id: plan_morning title: "Morning routine"
$s1 = false
$s2 = false
$s3 = false
$s4 = false
$s5 = false
$s6 = false
root = Card(gap: m, enter: fade) [
  Title("Morning routine", subtitle: "{done} of 6 steps completed", icon: "wb_sunny"),
  Progress(done / 6, label: "Daily progress", showValue: true, tone: done == 6 ? success : primary),
  Column(gap: xs) [
    Check($s1, "1. Drink 500 ml of water"),
    Check($s2, "2. Make the bed & open curtains"),
    Check($s3, "3. 15 min stretch or quick walk"),
    Check($s4, "4. Shower & get dressed"),
    Check($s5, "5. High-protein breakfast"),
    Check($s6, "6. Pick today's top 3 priorities")
  ],
  when(done == 6, Callout("All 6 steps complete—have a great day!", kind: success)),
  Button("Reset checklist", variant: outlined, icon: "refresh", onTap: [!set($s1, false), !set($s2, false), !set($s3, false), !set($s4, false), !set($s5, false), !set($s6, false), !haptic(click)])
]
done = count([$s1, $s2, $s3, $s4, $s5, $s6], x => x)
```
