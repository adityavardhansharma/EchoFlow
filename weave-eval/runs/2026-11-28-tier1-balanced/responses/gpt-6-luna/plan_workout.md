Here’s a balanced week with three strength sessions, two cardio days, and two rest days. Adjust intensity to your fitness level and take a rest day if you feel unusually sore or unwell.

```weave
@weave 1 id: weekly_workout title: "Weekly workout plan"
root = Column(gap: s, scroll: true) [
  List(week, render: auto, divider: true),
  Callout("Warm up before training, cool down afterward, and choose weights and pace you can control with good form.", kind: tip)
]
week = [
  {title: "Monday · Strength", subtitle: "Full body: squat, hinge, push, pull, core · 2–3 sets each"},
  {title: "Tuesday · Cardio", subtitle: "Easy to moderate walk, cycle, or swim · 30–40 minutes"},
  {title: "Wednesday · Strength", subtitle: "Full body: split squat, glute bridge, overhead press, row, core"},
  {title: "Thursday · Rest", subtitle: "Rest or gentle mobility"},
  {title: "Friday · Cardio", subtitle: "Steady cardio · 30–40 minutes at a conversational pace"},
  {title: "Saturday · Strength", subtitle: "Full body: step-up, hip hinge, chest press, pulldown, core"},
  {title: "Sunday · Rest", subtitle: "Recover, sleep well, and prepare for the coming week"}
]
```
