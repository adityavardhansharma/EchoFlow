Here is a weekly workout plan balanced across 3 strength days, 2 cardio days, and 2 rest days.

```weave
@weave 1 id: plan_workout title: "Weekly Workout Plan"
$filter = "All"
root = Card(gap: m) [
  Title("Weekly Workout Plan", subtitle: "3 strength · 2 cardio · 2 rest days", icon: "fitness_center"),
  Chips($filter, options: ["All", "Strength", "Cardio", "Rest"]),
  List(shown, render: d => Item("{d.day}: {d.focus}", subtitle: d.plan, trail: Badge(d.type, tone: d.tone)))
]
week = [
  {day: "Mon", type: "Strength", tone: primary, focus: "Upper Body", plan: "45 min: push-ups/bench press, rows, overhead press, curls (3×10)."},
  {day: "Tue", type: "Cardio", tone: secondary, focus: "Steady-State Cardio", plan: "35 min brisk jog, cycling, or elliptical at conversational pace."},
  {day: "Wed", type: "Strength", tone: primary, focus: "Lower Body", plan: "45 min: squats, Romanian deadlifts, lunges, calf raises (3×10)."},
  {day: "Thu", type: "Rest", tone: neutral, focus: "Active Recovery", plan: "20 min easy walk + gentle stretching and foam rolling."},
  {day: "Fri", type: "Strength", tone: primary, focus: "Full Body & Core", plan: "45 min: kettlebell swings/deadlifts, pull-ups, planks (3×12)."},
  {day: "Sat", type: "Cardio", tone: secondary, focus: "Intervals / Sport", plan: "30 min intervals (1 min fast, 2 min easy) or swimming/sport."},
  {day: "Sun", type: "Rest", tone: neutral, focus: "Full Rest", plan: "No structured workout—focus on sleep, hydration, and recovery."}
]
shown = $filter == "All" ? week : filter(week, d => d.type == $filter)
on change($filter) -> !haptic(tick)
```
