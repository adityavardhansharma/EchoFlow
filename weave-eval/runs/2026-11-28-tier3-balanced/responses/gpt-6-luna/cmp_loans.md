Here’s the estimated EMI and total interest for each ₹40 lakh offer.

```weave
@weave 1 id: loan_compare title: "Home loan offers"
root = Column(gap: m) [
  Card(gap: s) [
    Title("Bank A · 8.5% · 20 years"),
    Metric("Monthly EMI", emi(4000000, 0.085, 20), format: inr, tone: primary),
    Metric("Total interest", emi(4000000, 0.085, 20) * 240 - 4000000, format: inr, tone: tertiary)
  ],
  Card(gap: s) [
    Title("Bank B · 8.9% · 15 years"),
    Metric("Monthly EMI", emi(4000000, 0.089, 15), format: inr, tone: primary),
    Metric("Total interest", emi(4000000, 0.089, 15) * 180 - 4000000, format: inr, tone: tertiary)
  ]
]
```
