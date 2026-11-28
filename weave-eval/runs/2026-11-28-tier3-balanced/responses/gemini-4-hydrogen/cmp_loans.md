Here is a comparison of the two ₹40 lakh home loan offers showing monthly EMI and total interest.

```weave
@weave 1 id: cmp_loans title: "Home Loan Comparison"
$principal = 4000000
root = Card(gap: m) [
  Title("₹40 Lakh Home Loan Offers", subtitle: "Bank A (8.5%, 20 yrs) vs Bank B (8.9%, 15 yrs)", icon: "account_balance"),
  Section(title: "Bank A — 8.5% for 20 years") [
    Stat [
      Metric("Monthly EMI", emiA, format: inr, tone: primary),
      Metric("Total interest", intA, format: inrCompact, tone: tertiary),
      Metric("Total paid", totalA, format: inrCompact, tone: neutral)
    ]
  ],
  Divider(),
  Section(title: "Bank B — 8.9% for 15 years") [
    Stat [
      Metric("Monthly EMI", emiB, format: inr, tone: primary),
      Metric("Total interest", intB, format: inrCompact, tone: tertiary),
      Metric("Total paid", totalB, format: inrCompact, tone: neutral)
    ]
  ],
  BarChart(interestBars, x: "bank", y: "interest", h: m),
  Callout("Bank B costs **{emiB - emiA | inr}/mo** more in EMI, but saves **{intA - intB | inr}** in total interest.", kind: tip)
]
emiA = emi($principal, 0.085, 20)
totalA = emiA * 20 * 12
intA = totalA - $principal
emiB = emi($principal, 0.089, 15)
totalB = emiB * 15 * 12
intB = totalB - $principal
interestBars = [
  {bank: "Bank A (20y)", interest: round(intA, 0)},
  {bank: "Bank B (15y)", interest: round(intB, 0)}
]
```
