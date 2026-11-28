Visits rose from 1,200 in May to 2,600 in October: **up 1,400 visits, or 116.7%**.

```weave
@weave 1 id: website_visits title: "Website visits"
root = Column(gap: m) [Title("Monthly visits"), LineChart(data, x: "month", y: "visits", h: m), Stat [Metric("May", 1200), Metric("October", 2600), Metric("Growth", 1400 / 1200, format: percent, tone: success)]]
data = [{month: "May", visits: 1200}, {month: "Jun", visits: 1500}, {month: "Jul", visits: 1350}, {month: "Aug", visits: 1800}, {month: "Sep", visits: 2100}, {month: "Oct", visits: 2600}]
```
