Here’s a relaxed two-day Jaipur itinerary, grouped by time of day.

```weave
@weave 1 id: jaipur_trip title: "Jaipur in two days"
root = Column(gap: m, scroll: true) [
  Card(gap: s) [
    Title("Day 1", subtitle: "Old City and Amber"),
    Item(title: "Morning · Amber Fort", subtitle: "Start early; allow a few hours for the fort and views."),
    Item(title: "Afternoon · City Palace and Jantar Mantar", subtitle: "Explore the palace complex and nearby observatory."),
    Item(title: "Evening · Hawa Mahal and Johari Bazaar", subtitle: "See the façade in the softer evening light, then browse the market.")
  ],
  Card(gap: s) [
    Title("Day 2", subtitle: "Gardens, crafts and food"),
    Item(title: "Morning · Hawa Mahal area and breakfast", subtitle: "Enjoy a local breakfast and take photos before the busiest hours."),
    Item(title: "Afternoon · Albert Hall Museum and Ram Niwas Garden", subtitle: "Visit the museum, then take a break in the garden."),
    Item(title: "Evening · Nahargarh Fort", subtitle: "Catch sunset and city views; arrange transport back in advance.")
  ],
  Callout("Check opening hours and local transport before setting out; Jaipur can be hot, so carry water and plan shade breaks.", kind: info)
]
```
