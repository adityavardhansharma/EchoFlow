Here is the 10-year total cash outflow comparison between renting (with 5% annual increases) and paying a fixed ₹55,000 EMI.

```weave
@weave 1 id: cmp_rent title: "Rent vs Buy (10 Years)"
root = Card(gap: m) [
  Title("Rent vs. Buy Over 10 Years", subtitle: "Cumulative cash paid year by year"),
  Stat [
    Metric("10-Yr Rent Paid", totalRent, format: inrCompact, tone: primary),
    Metric("10-Yr EMI Paid", totalEmi, format: inrCompact, tone: secondary),
    Metric("Outflow Diff", totalEmi - totalRent, format: inrCompact, tone: success)
  ],
  Chart(yearly, h: m) [
    line(x: "year", y: "cumRent", tone: primary, points: true),
    line(x: "year", y: "cumEmi", tone: secondary, points: true)
  ],
  Table(yearly, cols: [
    col("Year", "year"),
    col("Rent / Yr", "rentYr", format: inr, align: end),
    col("Cum. Rent", "cumRent", format: inrCompact, align: end),
    col("Cum. EMI", "cumEmi", format: inrCompact, align: end)
  ])
]
yearly = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10] |> map(y => {
  year: "Y" + str(y),
  rentYr: round(30000 * 12 * pow(1.05, y - 1), 0),
  cumRent: round(360000 * (pow(1.05, y) - 1) / 0.05, 0),
  cumEmi: 55000 * 12 * y
})
totalRent = sum(yearly |> map(r => r.rentYr))
totalEmi = 55000 * 12 * 10
```

Over 10 years, renting totals **₹45,28,041** (~₹45.28 lakh) compared to **₹66,00,000** (₹66 lakh) in EMI payments—a **₹20.72 lakh** lower cash outflow—though buying builds equity in the property while rent does not.
