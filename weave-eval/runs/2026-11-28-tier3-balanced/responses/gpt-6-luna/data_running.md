You ran **33 km** this week, averaging about **4.7 km per day** across all seven days.

```weave
@weave 1 id: running_log title: "Weekly running"
data = [{day: "Mon", km: 5}, {day: "Tue", km: 0}, {day: "Wed", km: 7}, {day: "Thu", km: 3}, {day: "Fri", km: 0}, {day: "Sat", km: 12}, {day: "Sun", km: 6}]
root = Column(gap: m) [
  Title("Running log", subtitle: "Kilometers per day"),
  BarChart(data, x: "day", y: "km", h: m),
  Stat [
    Metric("Weekly total", sum(map(data, d => d.km)), suffix: " km"),
    Metric("Daily average", avg(map(data, d => d.km)), format: num(1), suffix: " km")
  ]
]
```
