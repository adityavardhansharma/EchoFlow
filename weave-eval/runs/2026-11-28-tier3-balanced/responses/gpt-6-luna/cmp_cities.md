Here’s a monthly cost comparison using the rent, food and transport estimates you provided.

```weave
@weave 1 id: city_costs title: "Monthly city costs"
root = Column(gap: m) [
  Title("Compare monthly costs"),
  Card(gap: s) [
    Title("Bengaluru"),
    Text("Rent ₹28,000 · Food ₹12,000 · Transport ₹4,000"),
    Metric("Total", 44000, format: inr, tone: primary)
  ],
  Card(gap: s) [
    Title("Pune"),
    Text("Rent ₹20,000 · Food ₹10,000 · Transport ₹3,000"),
    Metric("Total", 33000, format: inr, tone: primary)
  ],
  Card(gap: s) [
    Title("Hyderabad"),
    Text("Rent ₹18,000 · Food ₹10,000 · Transport ₹3,500"),
    Metric("Total", 31500, format: inr, tone: primary)
  ]
]
```
