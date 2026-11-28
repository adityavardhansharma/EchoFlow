Visits rose from 1,200 in May to 2,600 in October: an increase of **1,400 visits**, or **116.7%**.

```weave
@weave 1 id: site_visits title: "Website visits"
root = Card(gap: m) [
  Title("Monthly visits", subtitle: "May–October"),
  LineChart(months, x: "month", y: "visits", h: m),
  Metric("Growth", (last(months).visits - first(months).visits) / first(months).visits, format: percent),
  Text("Change in visits: {last(months).visits - first(months).visits | int}")
]
months = [
  {month: "May", visits: 1200}, {month: "Jun", visits: 1500}, {month: "Jul", visits: 1350},
  {month: "Aug", visits: 1800}, {month: "Sep", visits: 2100}, {month: "Oct", visits: 2600}
]
```
