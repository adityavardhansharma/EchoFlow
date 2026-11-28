```weave
@weave 1 id: population title: "Population by country"
data = [{country: "India", population: 1441}, {country: "China", population: 1425}, {country: "USA", population: 341}, {country: "Indonesia", population: 279}, {country: "Pakistan", population: 245}]
root = Column(gap: m) [
  Title("Population", subtitle: "Millions"),
  BarChart(data, x: "country", y: "population", h: m),
  Table(data, cols: [col("Country", "country"), col("Population (M)", "population")])
]
```
