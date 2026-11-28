Here is a 6-month wedding planning timeline from big bookings down to wedding-day coordination.

```weave
@weave 1 id: plan_wedding title: "Wedding planning timeline"
$stage = "All"
milestones = [
  {when: "6 months before", stage: "Early", tasks: "Set budget & guest count; book venue, caterer & photographer; shortlist decor theme."},
  {when: "4 months before", stage: "Mid", tasks: "Send save-the-dates; book makeup artist, DJ/band & mehendi; order wedding outfits."},
  {when: "2 months before", stage: "Mid", tasks: "Send formal invitations; finalise menu tasting, floral mockups & hotel blocks for guests."},
  {when: "1 month before", stage: "Final", tasks: "Confirm RSVPs & seating chart; do final outfit fittings; lock vendor payment schedule."},
  {when: "1 week before", stage: "Final", tasks: "Reconfirm arrival times with all vendors; pack emergency kit & rings; delegate day-of leads."},
  {when: "Wedding day", stage: "Day", tasks: "Eat breakfast, hand off phones to coordinators, soak in the moments and celebrate!"}
]
root = Card(gap: m, enter: fade) [
  Title("6-month wedding timeline", icon: "favorite"),
  Chips($stage, options: ["All", "Early", "Mid", "Final", "Day"]),
  Timeline(shown, time: m => m.when, render: m => Text(m.tasks))
]
shown = $stage == "All" ? milestones : filter(milestones, m => m.stage == $stage)
on change($stage) -> !haptic(tick)
```
