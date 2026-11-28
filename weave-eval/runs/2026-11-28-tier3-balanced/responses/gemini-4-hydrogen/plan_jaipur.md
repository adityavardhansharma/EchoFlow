Here is a 2-day Jaipur itinerary organized by morning, afternoon, and evening.

```weave
@weave 1 id: plan_jaipur title: "2-Day Jaipur Itinerary"
$day = 0
root = Card(gap: m) [
  Title("2-Day Jaipur Itinerary", subtitle: "Forts, palaces, and bazaars", icon: "temple_hindu"),
  Tabs($day, labels: ["Day 1: Forts", "Day 2: Old City"]) [day1View, day2View]
]
day1View = Timeline(day1, time: i => i.slot, render: i => Column(gap: xxs) [
  Text(i.place, style: titleSmall),
  Text(i.note, style: bodySmall, tone: muted)
])
day2View = Timeline(day2, time: i => i.slot, render: i => Column(gap: xxs) [
  Text(i.place, style: titleSmall),
  Text(i.note, style: bodySmall, tone: muted)
])
day1 = [
  {slot: "Morning", place: "Amber Fort & Panna Meena Kund", note: "Arrive by 8:30 am to beat the heat; walk the stepwell nearby."},
  {slot: "Afternoon", place: "Jal Mahal & Jaigarh Fort", note: "Photo stop at Jal Mahal, then panoramic views and Jaivana cannon at Jaigarh."},
  {slot: "Evening", place: "Nahargarh Fort Sunset & Dinner", note: "Watch sunset over the Pink City, followed by Rajasthani thali."}
]
day2 = [
  {slot: "Morning", place: "Hawa Mahal & Jantar Mantar", note: "Start early for morning light on Hawa Mahal, then explore the astronomical observatory."},
  {slot: "Afternoon", place: "City Palace & Albert Hall Museum", note: "Tour the royal courtyards and museum galleries indoors during peak afternoon."},
  {slot: "Evening", place: "Johari & Bapu Bazaar + LMB", note: "Browse textiles and handicrafts, and end with lassi or kulfi on MI Road."}
]
on change($day) -> !haptic(tick)
```
