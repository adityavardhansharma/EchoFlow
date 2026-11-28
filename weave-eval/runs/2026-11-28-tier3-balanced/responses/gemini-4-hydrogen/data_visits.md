Here is a chart of your website visits from May to October along with the overall growth.

```weave
@weave 1 id: data_visits title: "Website Visits (May–Oct)"
root = Card(gap: m) [
  Title("Website Visits", subtitle: "6-month traffic trend (May–Oct)", icon: "analytics"),
  Stat [
    Metric("October visits", lastVisits, format: int, delta: growthPct, deltaGood: up, tone: primary),
    Metric("Net increase", netGrowth, format: signed, tone: success),
    Metric("6-month total", totalVisits, format: int, tone: neutral)
  ],
  Chart(visits, h: m) [
    area(x: "month", y: "visits", tone: primary, opacity: 0.25),
    line(x: "month", y: "visits", tone: primary, points: true)
  ]
]
visits = [
  {month: "May", visits: 1200},
  {month: "Jun", visits: 1500},
  {month: "Jul", visits: 1350},
  {month: "Aug", visits: 1800},
  {month: "Sep", visits: 2100},
  {month: "Oct", visits: 2600}
]
firstVisits = first(visits).visits
lastVisits = last(visits).visits
netGrowth = lastVisits - firstVisits
growthPct = netGrowth / firstVisits
totalVisits = sum(map(visits, v => v.visits))
```
