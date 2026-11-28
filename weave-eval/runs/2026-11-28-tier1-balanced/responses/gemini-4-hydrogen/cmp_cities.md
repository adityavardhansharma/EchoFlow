Here is a breakdown of monthly living costs across Bengaluru, Pune, and Hyderabad.

```weave
@weave 1 id: cmp_cities title: "Monthly City Cost Comparison"
root = Card(gap: m) [
  Title("Monthly Living Costs", subtitle: "Rent, food, and transport in ₹"),
  Stat [
    Metric("Bengaluru", totalFor("Bengaluru"), format: inr, tone: error),
    Metric("Pune", totalFor("Pune"), format: inr, tone: info),
    Metric("Hyderabad", totalFor("Hyderabad"), format: inr, tone: success)
  ],
  BarChart(cities, x: "city", y: "total", h: m),
  Table(cities, cols: [
    col("City", "city"),
    col("Rent", "rent", format: inr, align: end),
    col("Food", "food", format: inr, align: end),
    col("Travel", "transport", format: inr, align: end),
    col("Total", "total", format: inr, align: end)
  ]),
  Callout("Hyderabad is the most affordable at {cheapest.total | inr}/month, saving {priciest.total - cheapest.total | inr} compared to Bengaluru.", kind: success, title: "Lowest Cost: {cheapest.city}")
]
raw = [
  {city: "Bengaluru", rent: 28000, food: 12000, transport: 4000},
  {city: "Pune", rent: 20000, food: 10000, transport: 3000},
  {city: "Hyderabad", rent: 18000, food: 10000, transport: 3500}
]
cities = raw |> map(c => merge(c, {total: c.rent + c.food + c.transport}))
cheapest = first(sortBy(cities, "total", desc: false))
priciest = first(sortBy(cities, "total", desc: true))
fn totalFor(name) = find(cities, c => c.city == name).total
```

Hyderabad has the lowest total at **₹31,500/month**, followed closely by Pune at **₹33,000/month**, while Bengaluru is the highest at **₹44,000/month**—mainly due to rent.
