Here is a balanced weekly workout schedule with 3 strength sessions, 2 cardio days, and 2 recovery days—filter by focus below.

```weave
@weave 1 id: plan_workout title: "Weekly workout plan"
$type = "All"
plan = [
  {day: "Mon", type: "Strength", focus: "Upper body (push/pull)", detail: "Bench press, rows, overhead press, lat pulldowns — 45 min"},
  {day: "Tue", type: "Cardio", focus: "Steady-state Zone 2", detail: "35 min brisk jog, cycling, or incline walk"},
  {day: "Wed", type: "Strength", focus: "Lower body & core", detail: "Squats, Romanian deadlifts, lunges, planks — 45 min"},
  {day: "Thu", type: "Rest", focus: "Active recovery", detail: "20 min easy walk + hip & shoulder mobility"},
  {day: "Fri", type: "Strength", focus: "Full-body compound", detail: "Deadlifts, push-ups, goblet squats, face pulls — 45 min"},
  {day: "Sat", type: "Cardio", focus: "Intervals / sports", detail: "25 min HIIT intervals, swimming, or a run"},
  {day: "Sun", type: "Rest", focus: "Full rest", detail: "Sleep in, light stretching, hydrate & prep for Monday"}
]
root = Card(gap: m, enter: fade) [
  Title("Weekly workout split", subtitle: "3 Strength · 2 Cardio · 2 Rest", icon: "fitness_center"),
  Chips($type, options: ["All", "Strength", "Cardio", "Rest"]),
  List(shown, divider: true, render: p => Item(
    "{p.day} — {p.focus}",
    subtitle: p.detail,
    overline: p.type,
    lead: Icon(p.type == "Strength" ? "fitness_center" : (p.type == "Cardio" ? "directions_run" : "self_improvement"), tone: p.type == "Strength" ? primary : (p.type == "Cardio" ? tertiary : success))
  ))
]
shown = $type == "All" ? plan : filter(plan, p => p.type == $type)
on change($type) -> !haptic(tick)
```
