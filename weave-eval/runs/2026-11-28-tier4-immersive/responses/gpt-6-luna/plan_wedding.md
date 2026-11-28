Here’s a month-by-month checklist to shape around your venue, traditions and priorities.

```weave
@weave 1 id: wedding_timeline title: "Wedding planning timeline"
root = Timeline([{t: "6 months", what: "Set budget and guest estimate; book venue and key vendors; choose date."}, {t: "5 months", what: "Choose wedding party; start attire shopping; plan ceremony details."}, {t: "4 months", what: "Book photographer, music and transport; send save-the-dates."}, {t: "3 months", what: "Plan menu and décor; arrange travel or accommodation; check legal requirements."}, {t: "2 months", what: "Send invitations; confirm attire fittings; draft day schedule."}, {t: "1 month", what: "Track RSVPs; confirm vendors and final numbers; prepare seating plan."}, {t: "1 week", what: "Reconfirm timings; pack essentials; delegate day-of tasks and rest."}, {t: "Day before", what: "Deliver items to venue; rehearse if planned; keep the evening calm."}, {t: "Wedding day", what: "Eat, hydrate, follow the schedule loosely and enjoy the celebration."}], time: i => i.t, render: i => Text(i.what))
```
