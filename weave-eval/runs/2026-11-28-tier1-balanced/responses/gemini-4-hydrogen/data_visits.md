Here is the 6-month website traffic trend from May to October along with the overall growth.

```weave
@weave 1 id: data_visits title: "Website Visits Trend"
root = Card(gap: m) [
  Title("Website Visits (May–Oct)", subtitle: "Monthly traffic and overall growth"),
  Stat [
    Metric("Growth (May–Oct)", pctGrowth, prefix: "+", suffix: "%", format: num(1), tone: success),
    Metric("Net Gain", absGrowth, format: signed, tone: primary),
    Metric("Oct Visits", lastVal, format: int)
  ],
  Chart(visits, h: m) [
    area(x: "month", y: "visits", tone: primary),
    line(x: "month", y: "visits", tone: primary, points: true)
  ],
  Table(visits, cols: [
    col("Month", "month"),
    col("Visits", "visits", format: int, align: end)
  ])
]
visits = [
  {month: "May", visits: 1200},
  {month: "Jun", visits: 1500},
  {month: "Jul", visits: 1350},
  {month: "Aug", visits: 1800},
  {month: "Sep", visits: 2100},
  {month: "Oct", visits: 2600}
]
firstVal = first(visits).visits
lastVal = last(visits).visits
absGrowth = lastVal - firstVal
pctGrowth = round((lastVal - firstVal) * 100 / firstVal, 1)
```

Traffic more than doubled from **1,200** visits in May to **2,600** in October—a gain of **+1,400 visits** (**+116.7%** growth).
