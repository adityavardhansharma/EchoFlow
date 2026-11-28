Here is a line chart of Delhi's average monthly maximum temperatures, highlighting May as the hottest month at 40 °C.

```weave
@weave 1 id: data_delhi_temp title: "Delhi Monthly Max Temp"
root = Card(gap: m) [
  Title("Delhi Avg Max Temperature", subtitle: "Monthly highs in °C", icon: "wb_sunny"),
  Chart(temps, h: m) [
    line(x: "month", y: "temp", tone: error, points: true),
    rule(y: maxTemp, tone: tertiary, label: "Peak {maxTemp}°C", dashed: true)
  ],
  Stat [
    Metric("Hottest month", "May ({maxTemp} °C)", tone: error),
    Metric("Coolest month", "Jan ({minTemp} °C)", tone: primary),
    Metric("Yearly avg", avgTemp, format: dec(1), suffix: " °C", tone: neutral)
  ],
  Callout("May reaches the highest average maximum at **{maxTemp} °C**, followed closely by June at 39 °C.", kind: warning)
]
temps = [
  {month: "Jan", temp: 21}, {month: "Feb", temp: 24}, {month: "Mar", temp: 30},
  {month: "Apr", temp: 36}, {month: "May", temp: 40}, {month: "Jun", temp: 39},
  {month: "Jul", temp: 35}, {month: "Aug", temp: 34}, {month: "Sep", temp: 34},
  {month: "Oct", temp: 33}, {month: "Nov", temp: 28}, {month: "Dec", temp: 23}
]
vals = map(temps, t => t.temp)
maxTemp = maxOf(vals)
minTemp = minOf(vals)
avgTemp = avg(vals)
```
