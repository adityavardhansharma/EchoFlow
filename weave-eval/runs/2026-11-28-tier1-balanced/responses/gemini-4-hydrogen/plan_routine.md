Here is a structured 7:00 AM to 10:00 PM daily routine for a remote worker, balancing deep focus blocks, breaks, and wind-down time.

```weave
@weave 1 id: plan_routine title: "Remote Worker Daily Routine"
root = Card(gap: m) [
  Title("Remote Worker Routine", subtitle: "7:00 AM – 10:00 PM schedule", icon: "schedule"),
  Stat [
    Metric("Deep Focus", focusHrs, format: num(1), suffix: " hrs", tone: primary),
    Metric("Daytime Breaks", breakHrs, format: num(1), suffix: " hrs", tone: success),
    Metric("Workday", workHrs, format: num(1), suffix: " hrs")
  ],
  List(blocks, render: b => Item(b.activity, overline: "{b.time} • {b.kind}", subtitle: b.note))
]
blocks = [
  {time: "07:00 – 08:00", kind: "Personal", hrs: 1.0, activity: "Morning routine & breakfast", note: "Hydrate, light stretch, and breakfast without checking work messages."},
  {time: "08:00 – 08:30", kind: "Admin", hrs: 0.5, activity: "Daily planning & triage", note: "Pick top 3 priorities and clear urgent emails or messages."},
  {time: "08:30 – 10:30", kind: "Focus", hrs: 2.0, activity: "Deep Focus Block 1", note: "Tackle your hardest creative or technical task with notifications off."},
  {time: "10:30 – 10:45", kind: "Break", hrs: 0.25, activity: "Morning reset break", note: "Step away from screens, grab water/coffee, and stretch."},
  {time: "10:45 – 12:30", kind: "Focus", hrs: 1.75, activity: "Deep Focus Block 2", note: "Continue primary project work before midday meetings."},
  {time: "12:30 – 13:30", kind: "Break", hrs: 1.0, activity: "Lunch & outdoor walk", note: "Eat away from your desk and get 15–20 minutes of daylight."},
  {time: "13:30 – 15:00", kind: "Collab", hrs: 1.5, activity: "Meetings & reviews", note: "Handle calls, PR/doc reviews, and async team check-ins."},
  {time: "15:00 – 15:15", kind: "Break", hrs: 0.25, activity: "Afternoon tea break", note: "Rest eyes and recharge before the final work sprint."},
  {time: "15:15 – 17:00", kind: "Focus", hrs: 1.75, activity: "Deep Focus Block 3", note: "Wrap up deliverables and unblock remaining tasks."},
  {time: "17:00 – 17:30", kind: "Admin", hrs: 0.5, activity: "Shutdown ritual", note: "Update task status, note tomorrow's first step, and close work apps."},
  {time: "17:30 – 19:30", kind: "Personal", hrs: 2.0, activity: "Exercise & errands", note: "Workout, commute-free hobby time, or personal chores."},
  {time: "19:30 – 21:00", kind: "Personal", hrs: 1.5, activity: "Dinner & relaxation", note: "Unwind with family, friends, or entertainment."},
  {time: "21:00 – 22:00", kind: "Personal", hrs: 1.0, activity: "Evening wind-down", note: "Dim screens, read or journal, and prep for sleep at 10 PM."}
]
focusHrs = sum(blocks |> filter(b => b.kind == "Focus") |> map(b => b.hrs))
breakHrs = sum(blocks |> filter(b => b.kind == "Break") |> map(b => b.hrs))
workHrs = sum(blocks |> filter(b => b.kind == "Focus" or b.kind == "Admin" or b.kind == "Collab") |> map(b => b.hrs))
```

Front-loading two deep focus blocks before lunch protects your highest-energy hours, while clustering meetings in the early afternoon and keeping a hard 5:30 PM shutdown preserves work–life boundaries.
