Here is your 6-month website traffic trend from May to October along with the overall growth rate.

```weave
@weave 1 id: website_visits title: "Website visits"
visits = [
  {month: "May", visits: 1200},
  {month: "Jun", visits: 1500},
  {month: "Jul", visits: 1350},
  {month: "Aug", visits: 1800},
  {month: "Sep", visits: 2100},
  {month: "Oct", visits: 2600}
]
root = Card(gap: m, enter: fade) [
  Title("Website visits (May–Oct)", icon: "insights"),
  Stat [
    Metric("October visits", lastVal, format: int, delta: growthRate, deltaFormat: percent, deltaGood: up, tone: primary, size: l),
    Metric("Net increase", lastVal - firstVal, format: signed, tone: success),
    Metric("6-mo average", avg(map(visits, v => v.visits)), format: int, tone: secondary)
  ],
  Chart(visits, h: m) [
    area(x: "month", y: "visits", tone: primary),
    line(x: "month", y: "visits", tone: primary, points: true)
  ]
]
firstVal = first(visits).visits
lastVal = last(visits).visits
growthRate = (lastVal - firstVal) / firstVal
```
