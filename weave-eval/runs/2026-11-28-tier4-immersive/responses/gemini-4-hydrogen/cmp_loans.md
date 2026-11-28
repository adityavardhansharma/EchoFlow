Here is a side-by-side comparison of both ₹40 lakh home loan offers showing monthly EMI, total interest, and total repayment.

```weave
@weave 1 id: cmp_loans title: "Home loan offers"
principal = 4000000
emiA = emi(principal, 0.085, 20)
emiB = emi(principal, 0.089, 15)
intA = emiA * 20 * 12 - principal
intB = emiB * 15 * 12 - principal
root = Card(gap: m, enter: fade) [
  Title("₹40 lakh home loan comparison", icon: "account_balance"),
  Surface(tone: primary, emphasis: low, pad: m, shape: m) [
    Column(gap: xs) [
      Title("Bank A — 8.5% for 20 years", style: titleSmall),
      Stat [
        Metric("Monthly EMI", emiA, format: inr, tone: primary),
        Metric("Total interest", intA, format: inrCompact, tone: tertiary)
      ]
    ]
  ],
  Surface(tone: secondary, emphasis: low, pad: m, shape: m) [
    Column(gap: xs) [
      Title("Bank B — 8.9% for 15 years", style: titleSmall),
      Stat [
        Metric("Monthly EMI", emiB, format: inr, tone: secondary),
        Metric("Total interest", intB, format: inrCompact, tone: success)
      ]
    ]
  ],
  BarChart(chartRows, x: "bank", y: "interest", h: s),
  Callout("Bank B costs {emiB - emiA | inr}/month more in EMI, but saves {intA - intB | inrCompact} in total interest due to the shorter 15-year tenure.", kind: info)
]
chartRows = [
  {bank: "Bank A (20y)", interest: round(intA, 0)},
  {bank: "Bank B (15y)", interest: round(intB, 0)}
]
```
