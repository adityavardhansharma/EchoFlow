Visits rose from 1,200 in May to 2,600 in October: an increase of **1,400 visits**, or **116.7%**.

```weave
@weave 1 id: website_visits title: "Website visits"
data = [{month: "May", visits: 1200}, {month: "Jun", visits: 1500}, {month: "Jul", visits: 1350}, {month: "Aug", visits: 1800}, {month: "Sep", visits: 2100}, {month: "Oct", visits: 2600}]
root = Column(gap: m) [
  Title("Website visits", subtitle: "May–October"),
  LineChart(data, x: "month", y: "visits", h: m),
  Metric("Growth, May to October", (2600 - 1200) / 1200, format: percent)
]
```
