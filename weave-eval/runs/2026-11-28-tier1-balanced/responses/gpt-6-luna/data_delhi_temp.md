Delhi’s hottest month in this data is **May**, with an average monthly maximum of **40°C**.

```weave
@weave 1 id: delhi_temp title: "Delhi temperatures"
root = Card(gap: m) [
  Title("Average monthly high", subtitle: "Delhi · °C"),
  LineChart(months, x: "month", y: "temp", h: m),
  Callout("May is hottest at 40°C.", kind: info)
]
months = [
  {month: "Jan", temp: 21}, {month: "Feb", temp: 24}, {month: "Mar", temp: 30},
  {month: "Apr", temp: 36}, {month: "May", temp: 40}, {month: "Jun", temp: 39},
  {month: "Jul", temp: 35}, {month: "Aug", temp: 34}, {month: "Sep", temp: 34},
  {month: "Oct", temp: 33}, {month: "Nov", temp: 28}, {month: "Dec", temp: 23}
]
```
