Here’s a balanced remote-work day from 7 a.m. to 10 p.m.; shift the blocks to fit your commitments.

```weave
@weave 1 id: remote_day title: "Remote workday"
root = Timeline(items: [
  {t: "7:00", what: "Wake, hydrate and get ready"},
  {t: "7:30", what: "Breakfast and light movement"},
  {t: "8:30", what: "Plan the day and set priorities"},
  {t: "9:00", what: "Focus block 1 · deep work"},
  {t: "10:30", what: "Short screen break"},
  {t: "10:45", what: "Focus block 2 · deep work"},
  {t: "12:15", what: "Lunch away from your desk"},
  {t: "13:00", what: "Meetings and collaboration"},
  {t: "14:30", what: "Walk or stretch break"},
  {t: "14:45", what: "Focus block 3 · project work"},
  {t: "16:15", what: "Email, admin and wrap-up"},
  {t: "17:00", what: "Finish work; note tomorrow’s priorities"},
  {t: "18:00", what: "Exercise or personal time"},
  {t: "19:00", what: "Dinner"},
  {t: "20:00", what: "Relax and connect with others"},
  {t: "21:30", what: "Wind down; limit screens"},
  {t: "22:00", what: "Sleep"}
], time: i => i.t, render: i => Text(i.what))
```
