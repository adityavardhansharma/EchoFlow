Set your timeline and see the monthly amount needed to reach ₹3,00,000. This simple target divides the goal evenly and does not include interest.

```weave
@weave 1 id: savings_goal title: "Savings goal"
$months = 12
root = Column(gap: m) [
  Title("Save ₹3,00,000", subtitle: "Monthly contribution, excluding interest"),
  Slider($months, min: 1, max: 36, step: 1, label: "Months", suffix: " months", showValue: true),
  Metric("Save each month", 300000 / $months, format: inr, tone: success),
  Progress(1, label: "Goal amount", showValue: true)
]
```
