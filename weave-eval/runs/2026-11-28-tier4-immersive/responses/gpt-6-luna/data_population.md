Population figures in millions:

```weave
@weave 1 id: population title: "Population"
root = Column(gap: m) [Title("Population by country", subtitle: "Millions"), BarChart(data, x: "country", y: "millions", h: m), Table(data, cols: ["country", "millions"])]
data = [{country: "India", millions: 1441}, {country: "China", millions: 1425}, {country: "USA", millions: 341}, {country: "Indonesia", millions: 279}, {country: "Pakistan", millions: 245}]
```
