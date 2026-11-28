Here is your weekly running log with the total distance and daily average.

```weave
@weave 1 id: data_running title: "Weekly Running Log"
root = Card(gap: m) [
  Title("Weekly Running Log", subtitle: "Distance in kilometres"),
  Stat [
    Metric("Weekly Total", totalKm, format: int, suffix: " km", tone: primary),
    Metric("Daily Average", avgPerDay, format: num(2), suffix: " km"),
    Metric("Longest Run", best.km, format: int, suffix: " km ({best.day})", tone: success)
  ],
  BarChart(runs, x: "day", y: "km", h: m)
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
totalKm = sum(runs |> map(r => r.km))
avgPerDay = round(avg(runs |> map(r => r.km)), 2)
best = first(sortBy(runs, "km", desc: true))
```

You logged **33 km** across 5 active days this week—an average of **4.71 km/day** across all 7 days (or **6.6 km** per running day), anchored by Saturday's **12 km** long run.
