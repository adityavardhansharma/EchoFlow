Here is a 5-day exam week study timetable covering 5 subjects at 6 hours per day, giving each subject 6 total hours.

```weave
@weave 1 id: plan_study title: "Exam Week Study Timetable"
root = Card(gap: m) [
  Title("Exam Week Timetable", subtitle: "5 subjects • 5 days • 6 hours/day", icon: "school"),
  Stat [
    Metric("Total Study", totalHrs, format: int, suffix: " hrs", tone: primary),
    Metric("Per Day", 6, format: int, suffix: " hrs"),
    Metric("Per Subject", 6, format: int, suffix: " hrs", tone: success)
  ],
  List(days, render: d => Item("Morning: {d.s1} (2h)", overline: "{d.day} • {d.hrs} hrs", subtitle: "Afternoon: {d.s2} (2h)  |  Evening: {d.s3} (2h)")),
  Callout("Each subject appears 3 times across different days for spaced repetition, with no subject repeated on the same day.", kind: tip, title: "Spaced Rotation")
]
days = [
  {day: "Monday", hrs: 6, s1: "Maths", s2: "Physics", s3: "English"},
  {day: "Tuesday", hrs: 6, s1: "Chemistry", s2: "Comp. Sci", s3: "Maths"},
  {day: "Wednesday", hrs: 6, s1: "Physics", s2: "English", s3: "Chemistry"},
  {day: "Thursday", hrs: 6, s1: "Comp. Sci", s2: "Maths", s3: "Physics"},
  {day: "Friday", hrs: 6, s1: "English", s2: "Chemistry", s3: "Comp. Sci"}
]
totalHrs = sum(days |> map(d => d.hrs))
```

You can swap the subject names (Maths, Physics, Chemistry, English, Comp. Sci) for your exact exam papers—the rotation keeps every subject at **6 hours** across **3 separate 2-hour sessions**.
