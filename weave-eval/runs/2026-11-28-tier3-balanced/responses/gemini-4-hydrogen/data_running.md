Here is your weekly running log charted with your total distance and daily average.

```weave
@weave 1 id: data_running title: "Weekly Running Log"
root = Card(gap: m) [
  Title("Weekly Running Log", subtitle: "Distance in kilometres", icon: "directions_run"),
  Stat [
    Metric("Weekly total", totalKm, format: int, suffix: " km", tone: primary),
    Metric("Daily average", avgKm, format: dec(1), suffix: " km", tone: secondary),
    Metric("Active days", activeDays, format: int, suffix: " / 7", tone: success)
  ],
  BarChart(runs, x: "day", y: "km", h: m),
  Text("Longest run: **Saturday ({longest} km)**.", style: bodySmall, tone: muted)
]
runs = [
  {day: "Mon", km: 5},
  {day: "Tue", km: 0},
  {day: "Wed", km: 7},
  {day: "Thu", km: 3},
  {day: "Fri", km: 0},
  {day: "Sat", km: 12},
  {day: "Sun", km: 6}
]
totalKm = sum(map(runs, r => r.km))
avgKm = totalKm / len(runs)
activeDays = count(runs, r => r.km > 0)
longest = maxOf(map(runs, r => r.km))
```
