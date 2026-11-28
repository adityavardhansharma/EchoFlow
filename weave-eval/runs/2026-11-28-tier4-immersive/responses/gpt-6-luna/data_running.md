You ran **33 km** this week, averaging **4.7 km per day** across all seven days.

```weave
@weave 1 id: running title: "Weekly running"
root = Column(gap: m) [Title("This week", subtitle: "Distance in km"), BarChart(data, x: "day", y: "km", h: m), Stat [Metric("Weekly total", 33, suffix: " km"), Metric("Daily average", 33 / 7, format: dec(1), suffix: " km")]]
data = [{day: "Mon", km: 5}, {day: "Tue", km: 0}, {day: "Wed", km: 7}, {day: "Thu", km: 3}, {day: "Fri", km: 0}, {day: "Sat", km: 12}, {day: "Sun", km: 6}]
```
