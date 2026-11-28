Here is a structured 7 AM to 10 PM remote-work daily routine balancing deep focus blocks, meetings, and real breaks.

```weave
@weave 1 id: plan_routine title: "Remote work daily routine"
$filter = "All"
blocks = [
  {t: "07:00", title: "Wake, hydrate & light movement", kind: "Routine", note: "Sunlight, 20-min walk or stretch, no email yet"},
  {t: "08:00", title: "Breakfast & daily plan", kind: "Routine", note: "Pick your top 2 deep-work deliverables"},
  {t: "09:00", title: "Deep Work Block 1 (2h)", kind: "Deep Work", note: "Hardest creative/coding task; phone on DND"},
  {t: "11:00", title: "Movement & coffee break (20m)", kind: "Breaks", note: "Step away from screens, refill water"},
  {t: "11:20", title: "Standup, messages & collaboration", kind: "Routine", note: "Sync calls, Slack/email triage, PR reviews"},
  {t: "13:00", title: "Lunch & screen-free rest (1h)", kind: "Breaks", note: "Eat away from desk, short walk or power nap"},
  {t: "14:00", title: "Deep Work Block 2 (2h)", kind: "Deep Work", note: "Second high-focus block on core project"},
  {t: "16:00", title: "Tea & stretch break (15m)", kind: "Breaks", note: "Reset posture and eyes"},
  {t: "16:15", title: "Admin, wrap-up & tomorrow's list", kind: "Routine", note: "Clear inbox, update tasks, shut laptop at 17:30"},
  {t: "18:00", title: "Workout / evening outdoors", kind: "Breaks", note: "Hard mental boundary between work and home"},
  {t: "20:00", title: "Dinner & unwind", kind: "Routine", note: "Family, hobbies, reading"},
  {t: "22:00", title: "Lights out", kind: "Routine", note: "Screens off for 7.5–8h sleep"}
]
root = Card(gap: m, enter: fade) [
  Title("Remote worker schedule", subtitle: "7:00 AM – 10:00 PM", icon: "schedule"),
  Stat [
    Metric("Deep work", 4, suffix: " hrs", format: int, tone: primary),
    Metric("Breaks & exercise", 2.5, suffix: " hrs", format: dec(1), tone: success)
  ],
  Chips($filter, options: ["All", "Deep Work", "Breaks", "Routine"]),
  Timeline(shown, time: b => b.t, render: b => Column(gap: xxs) [
    Text("**{b.title}**"),
    Text(b.note, style: bodySmall, tone: muted)
  ])
]
shown = $filter == "All" ? blocks : filter(blocks, b => b.kind == $filter)
on change($filter) -> !haptic(tick)
```
