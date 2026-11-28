Over 10 years, rent totals ₹46.6 lakh with a 5% annual increase; fixed loan EMIs total ₹66 lakh.

```weave
@weave 1 id: rent_buy title: "Rent vs buy"
$rent = 30000
$annual = 0
root = Card(gap: m) [
  Title("Rent vs buy over 10 years"),
  Stat [
    Metric("Rent paid", rentTotal, format: inr, tone: secondary),
    Metric("Loan EMIs paid", 55000 * 12 * 10, format: inr, tone: primary)
  ],
  Chart(rentYears, h: m) [bar(x: "year", y: "rent", tone: secondary, labels: true)]
]
rentYears = map(range(1, 11), y => {year: y, rent: 30000 * 12 * pow(1.05, y - 1)})
rentTotal = sum(map(rentYears, y => y.rent))
```
