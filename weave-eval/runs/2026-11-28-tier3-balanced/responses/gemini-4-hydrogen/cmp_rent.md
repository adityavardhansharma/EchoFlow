Here is a 10-year comparison of renting with 5% annual increases versus paying a fixed ₹55,000 monthly home loan EMI.

```weave
@weave 1 id: cmp_rent title: "Rent vs Buy (10 Years)"
$rent = 30000
$hike = 5
$emi = 55000
root = Card(gap: m) [
  Title("Rent vs Buy over 10 Years", subtitle: "Total cash outflow comparison", icon: "real_estate_agent"),
  Slider($rent, min: 15000, max: 80000, step: 1000, label: "Starting monthly rent", format: inr),
  Slider($hike, min: 0, max: 12, step: 1, label: "Annual rent increase", suffix: "%"),
  Slider($emi, min: 25000, max: 120000, step: 1000, label: "Fixed monthly EMI", format: inr),
  Stat [
    Metric("Total rent (10 yrs)", totalRent, format: inrCompact, tone: primary),
    Metric("Total EMI (10 yrs)", totalEmi, format: inrCompact, tone: tertiary),
    Metric("Year 10 rent/mo", year10Rent, format: inr, tone: secondary)
  ],
  Chart(yearly, h: m) [
    line(x: "year", y: "rent_annual", tone: primary, points: true),
    line(x: "year", y: "emi_annual", tone: tertiary, dashed: true)
  ],
  Text("Over 10 years, EMI costs **{totalEmi - totalRent | inr}** {totalEmi > totalRent ? \"more\" : \"less\"} in cash outflow, while building home equity.", style: bodySmall, tone: muted)
]
yearsList = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10]
yearly = map(yearsList, y => {year: y, rent_annual: round(12 * $rent * pow(1 + $hike / 100, y - 1), 0), emi_annual: 12 * $emi})
totalRent = sum(map(yearly, r => r.rent_annual))
totalEmi = 12 * $emi * 10
year10Rent = $rent * pow(1 + $hike / 100, 9)
on change($rent) -> !haptic(tick)
```
