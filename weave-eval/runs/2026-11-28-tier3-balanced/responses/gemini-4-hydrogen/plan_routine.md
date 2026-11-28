Here is a structured daily routine for a remote worker from 7:00 am to 10:00 pm with focus blocks and breaks.

```weave
@weave 1 id: plan_routine title: "Remote Worker Daily Routine"
$filter = "All"
root = Card(gap: m) [
  Title("Remote Workday (7am–10pm)", subtitle: "Deep focus blocks balanced with breaks", icon: "schedule"),
  Chips($filter, options: ["All", "Focus", "Break", "Health"], scroll: true),
  Timeline(shown, time: i => i.t, render: i => Column(gap: xxs) [
    Row(justify: between) [
      Text(i.title, style: titleSmall),
      Badge(i.kind, tone: i.tone)
    ],
    Text(i.detail, style: bodySmall, tone: muted)
  ])
]
schedule = [
  {t: "07:00", title: "Wake up, hydrate & light movement", kind: "Health", tone: success, detail: "20 min stretch or walk + breakfast away from screens."},
  {t: "08:30", title: "Focus Block 1: Deep Work", kind: "Focus", tone: primary, detail: "90 min on your highest-priority task; Slack/email muted."},
  {t: "10:00", title: "Morning Reset Break", kind: "Break", tone: secondary, detail: "15 min tea/coffee, eye rest, and quick stretch."},
  {t: "10:15", title: "Focus Block 2: Collaboration & Core Work", kind: "Focus", tone: primary, detail: "Standup, code/doc reviews, and second priority block."},
  {t: "12:30", title: "Lunch & Screen-Free Break", kind: "Break", tone: secondary, detail: "Full 60 min away from your desk."},
  {t: "13:30", title: "Focus Block 3: Meetings & Execution", kind: "Focus", tone: primary, detail: "Scheduled calls and collaborative tasks."},
  {t: "15:30", title: "Afternoon Walk & Snack", kind: "Break", tone: secondary, detail: "20 min sunlight walk to beat the afternoon slump."},
  {t: "15:50", title: "Focus Block 4: Wrap-up & Tomorrow's Plan", kind: "Focus", tone: primary, detail: "Clear inbox, update tasks, and write 3 goals for tomorrow."},
  {t: "17:30", title: "Workout & Log Off", kind: "Health", tone: success, detail: "Close the laptop; 45 min strength, run, or cycling."},
  {t: "19:30", title: "Dinner & Personal Time", kind: "Break", tone: secondary, detail: "Cook, dine with family/friends, hobbies or reading."},
  {t: "21:30", title: "Wind Down for Sleep", kind: "Health", tone: success, detail: "Dim lights, screens off, prep for 10:00 pm sleep."}
]
shown = $filter == "All" ? schedule : filter(schedule, s => s.kind == $filter)
on change($filter) -> !haptic(tick)
```
