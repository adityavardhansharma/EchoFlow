Use this flexible 7 am–10 pm framework; shift blocks to match your working hours.

```weave
@weave 1 id: remote_day title: "Remote work day"
root = Column(gap: s) [
  Timeline([{t: "7:00", what: "Wake, wash and breakfast"}, {t: "8:00", what: "Plan the day and set up workspace"}, {t: "8:30", what: "Focus block 1 · priority work"}, {t: "10:00", what: "Break · stand, stretch, water"}, {t: "10:15", what: "Focus block 2"}, {t: "12:00", what: "Lunch away from the screen"}, {t: "13:00", what: "Meetings and collaborative work"}, {t: "14:30", what: "Short break"}, {t: "14:45", what: "Focus block 3"}, {t: "16:15", what: "Email, admin and tomorrow’s priorities"}, {t: "17:00", what: "Finish work and close down"}, {t: "18:00", what: "Exercise or fresh air"}, {t: "19:00", what: "Dinner and personal time"}, {t: "21:30", what: "Wind down; aim for a regular bedtime"}], time: i => i.t, render: i => Text(i.what)),
  Callout("Take screen breaks when you need them; this is a template, not a timetable you have to follow exactly.", kind: tip)
]
```
