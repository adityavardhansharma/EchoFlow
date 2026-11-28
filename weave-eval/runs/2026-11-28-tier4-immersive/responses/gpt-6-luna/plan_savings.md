Your goal is ₹3,00,000. Choose a timeline to see the monthly amount needed, before any interest or investment returns.

```weave
@weave 1 id: savings_goal title: "Savings goal"
$months = 12
root = Column(gap: m) [
  Metric("Target", 300000, format: inr, tone: primary, size: l),
  Slider($months, min: 1, max: 36, step: 1, label: "Months", suffix: " months"),
  Metric("Save each month", 300000 / $months, format: inr, tone: success),
  Text("That’s about {300000 / ($months * 4) | inr} per week. If you already have money set aside, subtract it from the target first.")
]
```
