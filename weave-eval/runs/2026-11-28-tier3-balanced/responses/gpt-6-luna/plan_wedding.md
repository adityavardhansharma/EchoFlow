A flexible six-month wedding timeline, counting back from your wedding day:

```weave
@weave 1 id: wedding_timeline title: "Wedding countdown"
root = Timeline(items: [
  {t: "6 months", what: "Set budget and guest list; book venue and key vendors; choose date and style."},
  {t: "5 months", what: "Shop for outfits; arrange photography, catering and entertainment."},
  {t: "4 months", what: "Send save-the-dates; plan ceremony details and travel or accommodation."},
  {t: "3 months", what: "Order invitations; confirm menu; plan décor and music."},
  {t: "2 months", what: "Send invitations; track RSVPs; schedule fittings and hair or makeup trials."},
  {t: "1 month", what: "Confirm vendors and final guest count; prepare seating plan and payment checklist."},
  {t: "1 week", what: "Pack essentials; reconfirm timings; delegate day-of tasks and rest."},
  {t: "Wedding day", what: "Eat, hydrate, keep the schedule handy, and enjoy celebrating."}
], time: i => i.t, render: i => Text(i.what))
```

Adapt the order to your venue, traditions and local booking timelines.
