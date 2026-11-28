Here is a cost-of-living comparison across Bengaluru, Pune, and Hyderabad, with a monthly or annual breakdown.

```weave
@weave 1 id: cmp_cities title: "City living costs"
$mode = "Monthly"
cities = [
  {city: "Bengaluru", rent: 28000, food: 12000, transport: 4000},
  {city: "Pune", rent: 20000, food: 10000, transport: 3000},
  {city: "Hyderabad", rent: 18000, food: 10000, transport: 3500}
]
root = Card(gap: m, enter: fade) [
  Title("Monthly living costs", subtitle: "Rent, food and transport", icon: "location_city"),
  Segmented($mode, options: ["Monthly", "Yearly"]),
  Stat [
    Metric("Bengaluru", (cities[0].rent + cities[0].food + cities[0].transport) * mult, format: inrCompact, tone: warning),
    Metric("Pune", (cities[1].rent + cities[1].food + cities[1].transport) * mult, format: inrCompact, tone: secondary),
    Metric("Hyderabad", (cities[2].rent + cities[2].food + cities[2].transport) * mult, format: inrCompact, tone: success)
  ],
  Chart(scaled, h: m) [
    bar(x: "city", y: "rent", stack: true, tone: primary),
    bar(x: "city", y: "food", stack: true, tone: secondary),
    bar(x: "city", y: "transport", stack: true, tone: tertiary)
  ],
  Table(tableRows, sort: true)
]
mult = $mode == "Yearly" ? 12 : 1
scaled = map(cities, c => {city: c.city, rent: c.rent * mult, food: c.food * mult, transport: c.transport * mult})
tableRows = map(scaled, c => {City: c.city, Rent: c.rent, Food: c.food, Transport: c.transport, Total: c.rent + c.food + c.transport})
on change($mode) -> !haptic(tick)
```
