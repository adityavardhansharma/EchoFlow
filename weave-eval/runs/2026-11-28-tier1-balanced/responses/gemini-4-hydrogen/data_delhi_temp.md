Here is Delhi's average monthly maximum temperature across the year, highlighting the May peak.

```weave
@weave 1 id: data_delhi_temp title: "Delhi Monthly Max Temperature"
root = Card(gap: m) [
  Title("Delhi Avg. Maximum Temperature", subtitle: "Monthly highs in °C"),
  Stat [
    Metric("Hottest Month", hottest.month, tone: error),
    Metric("Peak High", hottest.temp, suffix: "°C", tone: error),
    Metric("Annual Avg", annualAvg, format: num(1), suffix: "°C")
  ],
  Chart(temps, h: m) [
    line(x: "month", y: "temp", tone: error, points: true),
    rule(y: hottest.temp, tone: warning, label: "May peak: 40°C")
  ],
  Callout("{hottest.month} is the hottest month at {hottest.temp}°C, before monsoon rains moderate temperatures from July onward.", kind: warning, title: "Hottest Month: {hottest.month}")
]
temps = [
  {month: "Jan", temp: 21}, {month: "Feb", temp: 24}, {month: "Mar", temp: 30},
  {month: "Apr", temp: 36}, {month: "May", temp: 40}, {month: "Jun", temp: 39},
  {month: "Jul", temp: 35}, {month: "Aug", temp: 34}, {month: "Sep", temp: 34},
  {month: "Oct", temp: 33}, {month: "Nov", temp: 28}, {month: "Dec", temp: 23}
]
hottest = first(sortBy(temps, "temp", desc: true))
annualAvg = round(avg(temps |> map(t => t.temp)), 1)
```

**May** is the hottest month in Delhi with an average maximum of **40°C** (followed closely by June at 39°C), while January is the coolest at 21°C.
