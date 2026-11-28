Here is the population comparison across the five countries as a bar chart and sortable table.

```weave
@weave 1 id: pop_compare title: "Population (millions)"
countries = [
  {Country: "India", Population_M: 1441},
  {Country: "China", Population_M: 1425},
  {Country: "USA", Population_M: 341},
  {Country: "Indonesia", Population_M: 279},
  {Country: "Pakistan", Population_M: 245}
]
root = Card(gap: m, enter: fade) [
  Title("Top 5 countries by population", subtitle: "In millions", icon: "public"),
  Metric("Combined total", sum(map(countries, c => c.Population_M)), format: int, suffix: "M", tone: primary),
  BarChart(countries, x: "Country", y: "Population_M", horizontal: true, h: m),
  Table(countries, sort: true)
]
```
