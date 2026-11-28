Here is a 5-day exam week study timetable covering 5 subjects at 6 hours per day (6 total hours per subject).

```weave
@weave 1 id: plan_study title: "Exam Week Study Timetable"
$day = "Mon"
root = Card(gap: m) [
  Title("Exam Week Timetable", subtitle: "5 days × 6 hours/day (6 hrs per subject)", icon: "menu_book"),
  Chips($day, options: ["Mon", "Tue", "Wed", "Thu", "Fri"]),
  List(daySlots, render: s => Item(s.subject, subtitle: s.time, trail: Badge("2 hrs", tone: primary))),
  Divider(),
  Title("Full Week Overview", style: titleSmall),
  Table(timetable, sort: false)
]
timetable = [
  {day: "Mon", morning_9_11: "Maths", afternoon_2_4: "Physics", evening_6_8: "Chemistry"},
  {day: "Tue", morning_9_11: "English", afternoon_2_4: "Comp Sci", evening_6_8: "Maths"},
  {day: "Wed", morning_9_11: "Physics", afternoon_2_4: "Chemistry", evening_6_8: "English"},
  {day: "Thu", morning_9_11: "Comp Sci", afternoon_2_4: "Maths", evening_6_8: "Physics"},
  {day: "Fri", morning_9_11: "Chemistry", afternoon_2_4: "English", evening_6_8: "Comp Sci"}
]
cur = find(timetable, r => r.day == $day)
daySlots = [
  {time: "9:00 – 11:00 am", subject: cur.morning_9_11},
  {time: "2:00 – 4:00 pm", subject: cur.afternoon_2_4},
  {time: "6:00 – 8:00 pm", subject: cur.evening_6_8}
]
on change($day) -> !haptic(tick)
```
