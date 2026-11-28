Here is Delhi's average monthly maximum temperature across the year—tap °C or °F to switch units and spot the summer peak.

```weave
@weave 1 id: delhi_temp title: "Delhi max temperatures"
$unit = "°C"
raw = [
  {month: "Jan", c: 21}, {month: "Feb", c: 24}, {month: "Mar", c: 30},
  {month: "Apr", c: 36}, {month: "May", c: 40}, {month: "Jun", c: 39},
  {month: "Jul", c: 35}, {month: "Aug", c: 34}, {month: "Sep", c: 34},
  {month: "Oct", c: 33}, {month: "Nov", c: 28}, {month: "Dec", c: 23}
]
root = Card(gap: m, enter: fade) [
  Title("Delhi average max temperature", icon: "wb_sunny"),
  Segmented($unit, options: ["°C", "°F"]),
  Stat [
    Metric("Hottest (May)", peakVal, format: dec(1), suffix: " {$unit}", tone: error, size: l),
    Metric("Yearly average", avgVal, format: dec(1), suffix: " {$unit}", tone: primary),
    Metric("Coolest (Jan)", lowVal, format: dec(1), suffix: " {$unit}", tone: info)
  ],
  Chart(temps, h: m) [
    line(x: "month", y: "temp", tone: warning, points: true),
    rule(y: peakVal, tone: error, label: "May peak")
  ],
  Callout("May is the hottest month at {peakVal | dec(1)} {$unit}, just ahead of June ({junVal | dec(1)} {$unit}).", kind: warning)
]
fn toUnit(c) = $unit == "°F" ? c * 9 / 5 + 32 : c
temps = map(raw, r => {month: r.month, temp: round(toUnit(r.c), 1)})
peakVal = toUnit(40)
junVal = toUnit(39)
lowVal = toUnit(21)
avgVal = avg(map(temps, t => t.temp))
on change($unit) -> !haptic(tick)
```
