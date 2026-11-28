Here’s the comparison for a ₹40 lakh loan, assuming standard monthly reducing-balance EMIs and no fees or rate changes.

```weave
@weave 1 id: loan_compare title: "Home loan offers"
root = Card(gap: m) [
  Title("Compare loan offers", subtitle: "₹40 lakh principal"),
  Table(offers, cols: [col("Offer", "bank"), col("Monthly EMI", "emi", format: inr), col("Total interest", "interest", format: inr)])
]
offers = [
  {bank: "A · 8.5% · 20 years", emi: emi(4000000, 0.085, 20), interest: emi(4000000, 0.085, 20) * 240 - 4000000},
  {bank: "B · 8.9% · 15 years", emi: emi(4000000, 0.089, 15), interest: emi(4000000, 0.089, 15) * 180 - 4000000}
]
```

Bank B has the higher monthly payment, while its shorter term means less total interest.
