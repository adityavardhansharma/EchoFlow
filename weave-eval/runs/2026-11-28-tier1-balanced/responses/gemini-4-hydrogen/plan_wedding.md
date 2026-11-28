Here is a wedding planning timeline from 6 months out through the wedding day itself.

```weave
@weave 1 id: plan_wedding title: "Wedding Planning Timeline"
root = Card(gap: m) [
  Title("6-Month Wedding Timeline", subtitle: "Key milestones up to the wedding day", icon: "favorite"),
  List(milestones, render: m => Item(m.stage, overline: m.focus, subtitle: m.tasks))
]
milestones = [
  {stage: "6 Months Before", focus: "Foundation & Big Bookings", tasks: "Set total budget, draft guest list, lock ceremony & reception venues, and book photographer and caterer."},
  {stage: "4 Months Before", focus: "Attire & Decor", tasks: "Order outfits and schedule alterations, send Save-the-Dates, and book florist, decor, and DJ/music."},
  {stage: "2 Months Before", focus: "Invitations & Menu", tasks: "Send formal invitations, finalize menu tasting & cake, and arrange guest hotel blocks and transport."},
  {stage: "1 Month Before", focus: "RSVPs & Paperwork", tasks: "Track RSVPs, confirm final headcount with catering, apply for marriage license, and do final outfit fitting."},
  {stage: "1 Week Before", focus: "Logistics & Confirmation", tasks: "Confirm vendor arrival times, share run-of-show schedule, settle final balances, and pack an emergency kit."},
  {stage: "1 Day Before", focus: "Rehearsal & Prep", tasks: "Hold ceremony rehearsal and dinner, steam outfits, lay out rings and documents, and get an early night."},
  {stage: "Wedding Day", focus: "Celebrate", tasks: "Eat breakfast, start hair/makeup with buffer time, hand logistics to your point person, and enjoy the day."}
]
```

Booking the venue and major vendors first at the 6-month mark prevents availability bottlenecks, leaving the final month focused strictly on confirmations and logistics.
