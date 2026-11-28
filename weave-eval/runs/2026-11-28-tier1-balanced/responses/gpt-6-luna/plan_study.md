Here’s a 5-day timetable with six study hours each day. Since you didn’t name the subjects, I’ve labeled them 1–5; swap in your subjects and put the hardest ones in your best-focus slots.

```weave
@weave 1 id: exam_week title: "Five-day study plan"
root = Column(gap: s, scroll: true) [
  List(days, render: auto, divider: true),
  Text("Daily study time: 9:00–12:00 and 1:00–4:00, with a lunch break from 12:00–1:00. Take brief stretch and water breaks between study blocks.")
]
days = [
  {title: "Day 1", subtitle: "9–12: Subject 1 · 1–4: Subject 2"},
  {title: "Day 2", subtitle: "9–12: Subject 3 · 1–4: Subject 4"},
  {title: "Day 3", subtitle: "9–12: Subject 5 · 1–4: Subject 1"},
  {title: "Day 4", subtitle: "9–12: Subject 2 · 1–4: Subject 3"},
  {title: "Day 5", subtitle: "9–12: Subject 4 · 1–4: Subject 5"}
]
```

Use the first half of each session to review and the second half for practice questions and recall.
