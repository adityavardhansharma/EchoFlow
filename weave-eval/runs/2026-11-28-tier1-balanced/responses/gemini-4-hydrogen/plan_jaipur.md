Here is a balanced 2-day Jaipur itinerary organized by morning, afternoon, and evening.

```weave
@weave 1 id: plan_jaipur title: "2-Day Jaipur Itinerary"
root = Column(gap: m) [
  dayCard("Day 1 — Pink City & Sunset", "1", day1),
  dayCard("Day 2 — Amer & Local Culture", "2", day2)
]
day1 = [
  {slot: "Morning (8:30 AM – 12:30 PM)", place: "Hawa Mahal & City Palace", note: "Start early for soft light at Hawa Mahal, then walk to the City Palace courtyards and museum."},
  {slot: "Afternoon (12:30 PM – 4:30 PM)", place: "Jantar Mantar & Johari Bazaar", note: "Explore the astronomical observatory and break for a Rajasthani lunch and bazaar stroll."},
  {slot: "Evening (5:00 PM – 8:30 PM)", place: "Nahargarh Fort", note: "Head up the Aravalli hills for sunset views and dinner overlooking the lit-up Pink City."}
]
day2 = [
  {slot: "Morning (8:00 AM – 12:00 PM)", place: "Amber Fort & Panna Meena Stepwell", note: "Visit Sheesh Mahal inside Amber Fort before midday heat, then stop at the nearby stepwell."},
  {slot: "Afternoon (12:30 PM – 5:00 PM)", place: "Jal Mahal, Albert Hall & Bapu Bazaar", note: "Photo stop by Man Sagar Lake, cool off at Albert Hall Museum, and browse handicrafts."},
  {slot: "Evening (6:00 PM – 9:30 PM)", place: "Patrika Gate & Chokhi Dhani", note: "See the painted arches of Patrika Gate and enjoy folk performances with a traditional thali dinner."}
]
fn dayCard(heading, num, stops) = Card(gap: s) [
  Title(heading, subtitle: "Day {num} • Morning, afternoon & evening", icon: "explore"),
  List(stops, render: s => Item(s.place, overline: s.slot, subtitle: s.note))
]
```

Grouping the Walled City sights on Day 1 and the Amer corridor on Day 2 keeps travel time short and puts you at the forts before peak afternoon crowds and heat.
