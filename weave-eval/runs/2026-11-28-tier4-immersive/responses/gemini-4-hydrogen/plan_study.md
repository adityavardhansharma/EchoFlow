Here is a balanced 5-day exam-week timetable (6 hours/day, giving every subject 6 total hours across three 2-hour blocks).

```weave
@weave 1 id: plan_study title: "Exam week timetable"
$day = 0
schedule = [
  {s1: "Maths — Core concepts & derivations", s2: "Physics — Numericals", s3: "Chemistry — Organic mechanisms"},
  {s1: "English — Essay & comprehension", s2: "Computer Sci — Algorithms", s3: "Maths — Past papers"},
  {s1: "Physics — Theory & diagrams", s2: "Chemistry — Equations", s3: "English — Literature revision"},
  {s1: "Computer Sci — Coding practice", s2: "Maths — Timed mock", s3: "Physics — Weak topics"},
  {s1: "Chemistry — Formula sheet & mock", s2: "English — Grammar & speed", s3: "Computer Sci — Full mock"}
]
summary = [
  {Subject: "Maths", Hours: 6, Sessions: 3},
  {Subject: "Physics", Hours: 6, Sessions: 3},
  {Subject: "Chemistry", Hours: 6, Sessions: 3},
  {Subject: "English", Hours: 6, Sessions: 3},
  {Subject: "Computer Sci", Hours: 6, Sessions: 3}
]
root = Card(gap: m, enter: fade) [
  Title("Exam week study timetable", subtitle: "5 days × 6 hrs/day = 30 hrs total", icon: "menu_book"),
  Tabs($day, labels: ["Mon", "Tue", "Wed", "Thu", "Fri"]) [
    dayView(0), dayView(1), dayView(2), dayView(3), dayView(4)
  ],
  Divider(),
  Title("Weekly subject balance", style: titleSmall),
  Table(summary, sort: true)
]
fn dayView(i) = Column(gap: xs) [
  Item(schedule[i].s1, overline: "09:00 – 11:00 (2h)", lead: Icon("looks_one", tone: primary)),
  Item(schedule[i].s2, overline: "14:00 – 16:00 (2h)", lead: Icon("looks_two", tone: secondary)),
  Item(schedule[i].s3, overline: "18:00 – 20:00 (2h)", lead: Icon("looks_3", tone: tertiary))
]
on change($day) -> !haptic(tick)
```
