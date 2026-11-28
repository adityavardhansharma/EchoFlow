Here is a bar chart and sortable table of the population data in millions.

```weave
@weave 1 id: data_population title: "Population by Country"
root = Card(gap: m) [
  Title("Population (Millions)", subtitle: "Five most populous countries", icon: "public"),
  BarChart(countries, x: "country", y: "millions", h: m),
  Table(countries, sort: true),
  Text("Combined total: **{totalMillions | int} million** people.", style: bodySmall, tone: muted)
]
countries = [
  {country: "India", millions: 1441},
  {country: "China", millions: 1425},
  {country: "USA", millions: 341},
  {country: "Indonesia", millions: 279},
  {country: "Pakistan", millions: 245}
]
totalMillions = sum(map(countries, c => c.millions))
```
