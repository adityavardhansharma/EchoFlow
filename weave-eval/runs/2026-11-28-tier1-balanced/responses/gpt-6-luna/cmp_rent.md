Over 10 years, the rent starts at ₹30,000 per month and increases by 5% each year; the EMI stays at ₹55,000.

```weave
@weave 1 id: rent_buy title: "10-year payments"
root = Card(gap: m) [
  Title("Rent vs. loan EMI", subtitle: "Total cash paid over 10 years"),
  Stat [
    Metric("Rent", rent_total, format: inr),
    Metric("Loan EMI", emi_total, format: inr)
  ],
  Text("Rent total uses 12 monthly payments each year, with the annual rent increase applied at the start of each year.")
]
rent_total = 12 * sum(map(range(0, 10), i => 30000 * pow(1.05, i)))
emi_total = 55000 * 12 * 10
```

That works out to roughly **₹45.3 lakh in rent** versus **₹66 lakh in EMI payments** over the decade.
