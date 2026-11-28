EMI estimates from the stated rates and terms.
```weave
@weave 1 id: loans title: "Home loan offers"
fn emiA = emi(4000000, 0.085, 20)
fn emiB = emi(4000000, 0.089, 15)
root = Card(gap: m) [
  Table([{bank: "A", emi: emiA, interest: emiA * 240 - 4000000}, {bank: "B", emi: emiB, interest: emiB * 180 - 4000000}], cols: [col("Offer", "bank"), col("Monthly EMI", "emi"), col("Total interest", "interest")], sort: false)
]
```
