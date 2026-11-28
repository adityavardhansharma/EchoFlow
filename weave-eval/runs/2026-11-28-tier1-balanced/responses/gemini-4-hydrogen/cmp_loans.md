Here is a side-by-side comparison of both ₹40 lakh home loan offers, including monthly EMI and total interest.

```weave
@weave 1 id: cmp_loans title: "Home Loan Comparison"
root = Card(gap: m) [
  Title("₹40 Lakh Home Loan Offers", subtitle: "Monthly EMI vs. total interest paid"),
  Stat [
    Metric("Bank A EMI", offerA.emiVal, format: inr, tone: info),
    Metric("Bank B EMI", offerB.emiVal, format: inr, tone: primary)
  ],
  BarChart(offers, x: "bank", y: "interest", h: m),
  Table(offers, cols: [
    col("Offer", "bank"),
    col("Rate (%)", "ratePct", format: num(1), align: end),
    col("Years", "years", format: int, align: end),
    col("Monthly EMI", "emiVal", format: inr, align: end),
    col("Total Interest", "interest", format: inrCompact, align: end)
  ]),
  Callout("Bank B costs {offerB.emiVal - offerA.emiVal | inr}/mo more in EMI, but saves {offerA.interest - offerB.interest | inrCompact} in total interest by finishing 5 years earlier.", kind: tip, title: "Key Trade-off")
]
principal = 4000000
raw = [
  {bank: "Bank A", rate: 0.085, ratePct: 8.5, years: 20},
  {bank: "Bank B", rate: 0.089, ratePct: 8.9, years: 15}
]
offers = raw |> map(o => merge(o, {
  emiVal: round(emi(principal, o.rate, o.years), 0),
  interest: round(emi(principal, o.rate, o.years) * o.years * 12 - principal, 0)
}))
offerA = find(offers, o => o.bank == "Bank A")
offerB = find(offers, o => o.bank == "Bank B")
```

**Bank A** keeps your monthly outflow lower (about ₹34,713/mo vs. ₹40,333/mo), while **Bank B** cuts your total interest dramatically (around ₹32.6 lakh vs. ₹43.3 lakh) thanks to the shorter 15-year tenure.
