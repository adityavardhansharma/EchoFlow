Here is a wedding planning timeline from 6 months out through the wedding day, with key tasks at each milestone.

```weave
@weave 1 id: plan_wedding title: "6-Month Wedding Timeline"
root = Card(gap: m) [
  Title("Wedding Planning Timeline", subtitle: "6 months before to the big day", icon: "favorite"),
  Timeline(stages, time: s => s.when, render: s => Column(gap: xxs) [
    Text(s.title, style: titleSmall, tone: primary),
    Text(s.tasks, style: bodySmall)
  ])
]
stages = [
  {when: "6 months", title: "Budget, Venue & Key Vendors", tasks: "Set total budget and guest count; book ceremony & reception venues, caterer, and photographer."},
  {when: "4 months", title: "Attire, Décor & Entertainment", tasks: "Order wedding outfits and schedule fittings; book florist, DJ/band, makeup artist, and hotel room blocks."},
  {when: "3 months", title: "Invitations & Menu Tasting", tasks: "Finalize guest list, send invitations/save-the-dates, complete menu tasting, and plan honeymoon travel."},
  {when: "1 month", title: "RSVPs & Legal Paperwork", tasks: "Chase pending RSVPs, confirm final headcount with caterer, arrange marriage license/paperwork, and finalize seating."},
  {when: "1 week", title: "Confirmations & Packing", tasks: "Confirm arrival times with all vendors, assign point-of-contact helpers, pack outfits/rings, and hold rehearsal."},
  {when: "Wedding Day", title: "Celebrate & Stay Present", tasks: "Eat breakfast, hand off vendor envelopes/schedules to your coordinator, and enjoy every moment."}
]
```
