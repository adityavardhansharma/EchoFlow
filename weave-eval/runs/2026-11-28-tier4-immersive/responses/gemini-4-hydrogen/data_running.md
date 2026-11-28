Here is your weekly running log charted by day, along with your total distance and daily average.

```weave
@weave 1 id: running_log title: "Weekly running log"
runs = [
  {day: "Mon", km: 5}, {day: "Tue", km: 0}, {day: "Wed", km: 7},
  {day: "Thu", km: 3}, {day: "Fri", km: 0}, {day: "Sat", km: 12},
  {day: "Sun", km: 6}
]
root = Card(gap: m, enter: fade) [
  Title("Weekly running log", subtitle: "{activeDays} active days this week", icon: "directions_run"),
  Stat [
    Metric("Weekly total", totalKm, format: int, suffix: " km", tone: primary, size: l),
    Metric("Daily average", totalKm / 7, format: dec(1), suffix: " km", tone: secondary),
    Metric("Longest run", maxOf(map(runs, r => r.km)), format: int, suffix: " km", tone: success)
  ],
  Chart(runs, h: m) [
    bar(x: "day", y: "km", tone: primary),
    rule(y: totalKm / 7, tone: tertiary, label: "Avg")
  ]
]
totalKm = sum(map(runs, r => r.km))
activeDays = count(runs, r => r.km > 0)
```
