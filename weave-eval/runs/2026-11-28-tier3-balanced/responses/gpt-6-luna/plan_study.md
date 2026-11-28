Here’s a five-day exam-week timetable with six focused study hours each day. Take short breaks between blocks and a longer lunch break.

```weave
@weave 1 id: exam_week title: "Exam week study plan"
root = Column(gap: m) [
  Section(title: "Day 1 · Subject 1", open: true) [Item(title: "9:00–11:00", subtitle: "Review core concepts"), Item(title: "11:15–13:15", subtitle: "Practise questions"), Item(title: "14:15–16:15", subtitle: "Recall, correct mistakes and summarise")],
  Section(title: "Day 2 · Subject 2", open: false) [Item(title: "9:00–11:00", subtitle: "Review core concepts"), Item(title: "11:15–13:15", subtitle: "Practise questions"), Item(title: "14:15–16:15", subtitle: "Recall and review errors")],
  Section(title: "Day 3 · Subject 3", open: false) [Item(title: "9:00–11:00", subtitle: "Review core concepts"), Item(title: "11:15–13:15", subtitle: "Practise questions"), Item(title: "14:15–16:15", subtitle: "Recall and review errors")],
  Section(title: "Day 4 · Subject 4", open: false) [Item(title: "9:00–11:00", subtitle: "Review core concepts"), Item(title: "11:15–13:15", subtitle: "Practise questions"), Item(title: "14:15–16:15", subtitle: "Recall and review errors")],
  Section(title: "Day 5 · Subject 5", open: false) [Item(title: "9:00–11:00", subtitle: "Review core concepts"), Item(title: "11:15–13:15", subtitle: "Practise questions"), Item(title: "14:15–16:15", subtitle: "Recall and review errors")],
  Text("Use each subject’s syllabus to choose topics. If an exam falls earlier, move that subject to Day 1.")
]
```
