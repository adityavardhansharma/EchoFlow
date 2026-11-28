Here’s the view.

```weave
@weave 1 id: data_running title: "Weekly running"
root = Card(gap: m) [Title("Weekly running"), BarChart(rows, x: "day", y: "km", h: m), Metric("Weekly total", sum(map(rows, r => r.km)), suffix: " km"), Metric("Daily average", avg(map(rows, r => r.km)), format: dec(1), suffix: " km")]
rows = [{day: "Mon", km: 5}, {day: "Tue", km: 0}, {day: "Wed", km: 7}, {day: "Thu", km: 3}, {day: "Fri", km: 0}, {day: "Sat", km: 12}, {day: "Sun", km: 6}]
```