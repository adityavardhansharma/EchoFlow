Here’s a practical wedding planning timeline from six months out through the day itself.

```weave
@weave 1 id: wedding_timeline title: "Wedding timeline"
root = Column(gap: s, scroll: true) [
  List(timeline, render: auto, divider: true),
  Callout("Build in buffer time, confirm vendor arrival details, and delegate a point person for day-of questions.", kind: tip)
]
timeline = [
  {title: "6 months before", subtitle: "Set budget and guest list; book venue, officiant, and key vendors; choose wedding party."},
  {title: "4–5 months before", subtitle: "Choose attire; book photographer, florist, music, and transport; plan ceremony and reception."},
  {title: "3 months before", subtitle: "Send invitations; arrange accommodation and travel details; choose menu and order stationery."},
  {title: "2 months before", subtitle: "Track RSVPs; plan seating; confirm attire fittings; obtain required documents and licenses."},
  {title: "1 month before", subtitle: "Give final guest count to venue; confirm vendors, schedule, and payments; prepare emergency kit."},
  {title: "1 week before", subtitle: "Reconfirm arrival times; pack rings, documents, and essentials; share the schedule with helpers."},
  {title: "Day before", subtitle: "Rehearsal and rehearsal meal; deliver items to venue; rest and hydrate."},
  {title: "Wedding day", subtitle: "Eat breakfast, get ready with buffer time, bring rings and documents, and let your point person handle logistics."}
]
```
