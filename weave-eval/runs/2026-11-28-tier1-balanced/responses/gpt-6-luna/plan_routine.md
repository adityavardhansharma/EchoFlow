Here’s a balanced 7am–10pm routine with focused work periods and regular breaks.

```weave
@weave 1 id: remote_day title: "Remote workday"
root = Column(gap: s, scroll: true) [
  List(schedule, render: auto, divider: true),
  Callout("Take short screen breaks between focus blocks, and shift the schedule to fit your meetings and energy.", kind: tip)
]
schedule = [
  {title: "7:00 · Wake and get ready", subtitle: "Water, wash up, light movement"},
  {title: "7:30 · Breakfast and plan", subtitle: "Choose the day’s top priorities"},
  {title: "8:00 · Focus block 1", subtitle: "Deep work · silence notifications"},
  {title: "10:00 · Break", subtitle: "Walk, stretch, refill water"},
  {title: "10:15 · Focus block 2", subtitle: "Continue priority work"},
  {title: "12:15 · Lunch and reset", subtitle: "Step away from the desk"},
  {title: "1:00 · Meetings and collaboration", subtitle: "Batch calls and shared work"},
  {title: "2:30 · Break", subtitle: "Take a short screen-free pause"},
  {title: "2:45 · Focus block 3", subtitle: "Finish key tasks"},
  {title: "4:30 · Admin and wrap-up", subtitle: "Email, notes, plan tomorrow"},
  {title: "5:00 · Work ends", subtitle: "Close work apps and step away"},
  {title: "5:00–7:00 · Exercise and personal time", subtitle: "Move, shower, relax"},
  {title: "7:00 · Dinner", subtitle: "Take an unhurried meal"},
  {title: "8:00–10:00 · Leisure and wind-down", subtitle: "Keep the final stretch restful; aim for bed around 10"}
]
```
