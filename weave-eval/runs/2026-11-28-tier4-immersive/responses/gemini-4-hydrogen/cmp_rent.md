Here is a 10-year rent vs buy cash-outflow comparison, factoring in the 5% yearly rent increase against a fixed ₹55,000 EMI.

```weave
@weave 1 id: cmp_rent title: "Rent vs buy (10 yrs)"
$years = 10
baseRent = 30000
emiMonthly = 55000
hike = 0.05
root = Card(gap: m, enter: fade) [
  Title("Rent vs home loan EMI", subtitle: "Rent ₹30k (+5%/yr) vs fixed ₹55k EMI", icon: "real_estate_agent"),
  Slider($years, min: 1, max: 20, step: 1, label: "Horizon", suffix: " yrs", format: int),
  Stat [
    Metric("Total rent paid", totalRent, format: inrCompact, tone: primary, size: l),
    Metric("Total EMI paid", totalEmi, format: inrCompact, tone: tertiary, size: l)
  ],
  Metric("Cash difference", totalEmi - totalRent, format: inrCompact, tone: secondary),
  Chart(series, h: m) [
    line(x: "year", y: "rent", tone: primary),
    line(x: "year", y: "emi", tone: tertiary)
  ],
  Callout("By year {$years}, monthly rent reaches {baseRent * pow(1 + hike, $years - 1) | inr}/mo vs fixed {emiMonthly | inr} EMI.", kind: info)
]
yearlyRents = map(range($years), i => round(12 * baseRent * pow(1 + hike, i), 0))
cumRents = cumsum(yearlyRents)
totalRent = last(cumRents)
totalEmi = $years * 12 * emiMonthly
series = map(range($years), i => {year: i + 1, rent: cumRents[i], emi: (i + 1) * 12 * emiMonthly})
on change($years) -> !haptic(tick)
```
