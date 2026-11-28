Here is a balanced 7-day workout schedule with 3 strength days, 2 cardio days, and 2 rest days.

```weave
@weave 1 id: plan_workout title: "Weekly Workout Plan"
root = Card(gap: m) [
  Title("Weekly Workout Plan", subtitle: "3 strength • 2 cardio • 2 rest days", icon: "fitness_center"),
  Stat [
    Metric("Strength", strengthDays, format: int, suffix: " days", tone: primary),
    Metric("Cardio", cardioDays, format: int, suffix: " days", tone: info),
    Metric("Rest", restDays, format: int, suffix: " days", tone: success)
  ],
  List(plan, render: d => Item("{d.day} — {d.workout}", overline: d.type, subtitle: d.details))
]
plan = [
  {day: "Monday", type: "Strength", workout: "Upper Body Strength (45m)", details: "Push-ups or bench press, bent-over rows, overhead press, and plank holds."},
  {day: "Tuesday", type: "Cardio", workout: "Steady-State Cardio (35m)", details: "Moderate-pace run, cycling, or brisk incline walk in Zone 2."},
  {day: "Wednesday", type: "Rest", workout: "Active Recovery", details: "20-minute easy walk and gentle hip/shoulder mobility stretching."},
  {day: "Thursday", type: "Strength", workout: "Lower Body Strength (45m)", details: "Squats, Romanian deadlifts, reverse lunges, and calf raises."},
  {day: "Friday", type: "Cardio", workout: "Interval Cardio (30m)", details: "Warm-up, 8 rounds of 1-min fast / 2-min easy pace, plus 5-min cooldown."},
  {day: "Saturday", type: "Strength", workout: "Full-Body Strength (45m)", details: "Kettlebell swings, pull-ups or lat pulldowns, goblet squats, and dead bugs."},
  {day: "Sunday", type: "Rest", workout: "Full Rest", details: "Focus on sleep, hydration, and recovery for the week ahead."}
]
strengthDays = len(plan |> filter(d => d.type == "Strength"))
cardioDays = len(plan |> filter(d => d.type == "Cardio"))
restDays = len(plan |> filter(d => d.type == "Rest"))
```

Spacing the three strength sessions on Monday, Thursday, and Saturday gives your muscles 48+ hours to recover between lifting days while keeping cardio and rest evenly distributed.
