Here’s a six-hour study day across five subjects. Rotate which subject gets the first, freshest block each day.

```weave
@weave 1 id: exam_week title: "Exam week study plan"
root = Column(gap: m) [
  Text("Each day: 6 focused hours, split into four 90-minute blocks. Take 15-minute breaks between blocks and a longer lunch break."),
  Table([{day: "Mon", a: "Maths", b: "Biology", c: "History", d: "English"}, {day: "Tue", a: "Biology", b: "History", c: "English", d: "Chemistry"}, {day: "Wed", a: "History", b: "English", c: "Chemistry", d: "Maths"}, {day: "Thu", a: "English", b: "Chemistry", c: "Maths", d: "Biology"}, {day: "Fri", a: "Chemistry", b: "Maths", c: "Biology", d: "History"}], columns: [col("Day", "day"), col("Block 1", "a"), col("Block 2", "b"), col("Block 3", "c"), col("Block 4", "d")]),
  Callout("Use active recall and practice questions in each block; finish with a brief review of what needs another pass.", kind: tip)
]
```
