Here’s the view.

```weave
@weave 1 id: data_population title: "Population by country"
root = Card(gap: m) [Title("Population by country"), BarChart(rows, x: "country", y: "population", h: m), Table(rows, cols: [col("Country", "country"), col("Population (millions)", "population")])]
rows = [{country: "India", population: 1441}, {country: "China", population: 1425}, {country: "USA", population: 341}, {country: "Indonesia", population: 279}, {country: "Pakistan", population: 245}]
```