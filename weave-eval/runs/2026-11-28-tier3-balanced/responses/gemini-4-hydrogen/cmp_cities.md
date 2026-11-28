Here is a monthly cost comparison across Bengaluru, Pune, and Hyderabad.

```weave
@weave 1 id: cmp_cities title: "Monthly City Costs"
$metric = "total"
root = Card(gap: m) [
  Title("Monthly Living Costs", subtitle: "Rent, food, and transport comparison", icon: "location_city"),
  Stat [
    Metric("Bengaluru", totalBlr, format: inr, tone: tertiary),
    Metric("Pune", totalPun, format: inr, tone: secondary),
    Metric("Hyderabad", totalHyd, format: inr, tone: primary)
  ],
  Segmented($metric, options: ["total", "rent", "food", "transport"], labels: ["Total", "Rent", "Food", "Transport"]),
  BarChart(chartRows, x: "city", y: $metric, h: m),
  Table(rows, sort: true)
]
cities = [
  {city: "Bengaluru", rent: 28000, food: 12000, transport: 4000},
  {city: "Pune", rent: 20000, food: 10000, transport: 3000},
  {city: "Hyderabad", rent: 18000, food: 10000, transport: 3500}
]
rows = map(cities, c => {city: c.city, rent: c.rent, food: c.food, transport: c.transport, total: c.rent + c.food + c.transport})
chartRows = rows
totalBlr = 28000 + 12000 + 4000
totalPun = 20000 + 10000 + 3000
totalHyd = 18000 + 10000 + 3500
on change($metric) -> !haptic(tick)
```
