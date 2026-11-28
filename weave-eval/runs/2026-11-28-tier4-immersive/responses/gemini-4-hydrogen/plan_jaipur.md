Here is a 2-day Jaipur itinerary structured by morning, afternoon, and evening—switch tabs to explore each day.

```weave
@weave 1 id: plan_jaipur title: "2-day Jaipur itinerary"
$day = 0
day1 = [
  {time: "Morning", place: "Hawa Mahal & City Palace", note: "Arrive by 8:30 AM for soft light at Hawa Mahal, then walk to Jantar Mantar and City Palace."},
  {time: "Afternoon", place: "Lunch at LMB & Johari Bazaar", note: "Try Rajasthani thali at Laxmi Mishtan Bhandar and browse gems and textiles in the Pink City bazaars."},
  {time: "Evening", place: "Nahargarh Fort sunset", note: "Drive up before 5:30 PM for panoramic views of Jaipur lighting up at dusk."}
]
day2 = [
  {time: "Morning", place: "Amber Fort & Panna Meena Kund", note: "Beat the heat and crowds at Amber Fort (9 AM), then stop by the nearby stepwell."},
  {time: "Afternoon", place: "Jal Mahal & Albert Hall Museum", note: "Photo stop by Man Sagar Lake, lunch near MI Road, and an hour at Albert Hall Museum."},
  {time: "Evening", place: "Patrika Gate & Chokhi Dhani", note: "Golden-hour photos at Jawahar Circle's Patrika Gate followed by folk dinner at Chokhi Dhani."}
]
root = Card(gap: m, enter: fade) [
  Title("Jaipur 2-day itinerary", subtitle: "Morning, afternoon & evening plan", icon: "castle"),
  Tabs($day, labels: ["Day 1: Old City", "Day 2: Forts & Culture"]) [
    Timeline(day1, time: i => i.time, render: i => Column(gap: xxs) [Text("**{i.place}**"), Text(i.note, style: bodySmall, tone: muted)]),
    Timeline(day2, time: i => i.time, render: i => Column(gap: xxs) [Text("**{i.place}**"), Text(i.note, style: bodySmall, tone: muted)])
  ]
]
on change($day) -> !haptic(tick)
```
