Here is a bar chart and table comparing the populations of those five countries.

```weave
@weave 1 id: data_population title: "Population Comparison"
root = Card(gap: m) [
  Title("Population by Country", subtitle: "In millions"),
  Stat [
    Metric("Largest", top.country, suffix: " ({top.pop}M)", tone: primary),
    Metric("Combined Total", totalPop, format: int, suffix: "M")
  ],
  BarChart(countries, x: "country", y: "pop", h: m),
  Table(countries, cols: [
    col("Country", "country"),
    col("Population (M)", "pop", format: int, align: end),
    col("Share (%)", "share", format: num(1), align: end)
  ])
]
raw = [
  {country: "India", pop: 1441},
  {country: "China", pop: 1425},
  {country: "USA", pop: 341},
  {country: "Indonesia", pop: 279},
  {country: "Pakistan", pop: 245}
]
totalPop = sum(raw |> map(c => c.pop))
countries = raw |> map(c => merge(c, {share: round(c.pop * 100 / totalPop, 1)}))
top = first(sortBy(countries, "pop", desc: true))
```

Together these five countries total **3,731 million** people, with **India (1,441M)** and **China (1,425M)** together making up over three-quarters of that group.
