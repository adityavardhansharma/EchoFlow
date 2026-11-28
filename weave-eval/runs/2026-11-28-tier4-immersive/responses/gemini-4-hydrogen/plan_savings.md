Here is a savings goal planner for your ₹3,00,000 target—move the months slider to see how much you need to set aside each month.

```weave
@weave 1 id: plan_savings title: "Savings goal planner"
$months = 12
goal = 300000
root = Card(gap: m, enter: fade) [
  Title("₹3,00,000 Savings goal", subtitle: "Target reached in {$months} months", icon: "savings"),
  Slider($months, min: 3, max: 48, step: 1, label: "Timeframe", suffix: " months", format: int),
  Stat [
    Metric("Save per month", perMonth, format: inr, tone: primary, size: l),
    Metric("Save per week", perWeek, format: inr, tone: secondary)
  ],
  Chart(milestones, h: m) [
    area(x: "month", y: "saved", tone: primary),
    rule(y: goal, tone: success, label: "Goal ₹3L")
  ]
]
perMonth = goal / $months
perWeek = goal / ($months * 4.33)
milestones = map(range($months), i => {month: i + 1, saved: round(perMonth * (i + 1), 0)})
on change($months) -> !haptic(tick)
```
