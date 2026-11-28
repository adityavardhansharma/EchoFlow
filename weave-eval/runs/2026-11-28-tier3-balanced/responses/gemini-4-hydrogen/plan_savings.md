Here is a savings goal planner for ₹3,00,000 where you can adjust the timeline in months to see your required monthly savings.

```weave
@weave 1 id: plan_savings title: "Savings Goal Planner"
$goal = 300000
$months = 12
root = Card(gap: m) [
  Title("Savings Goal Planner", subtitle: "Target: {$goal | inr} in {$months} months", icon: "savings"),
  Slider($months, min: 1, max: 60, step: 1, label: "Timeline", suffix: " mos"),
  Slider($goal, min: 50000, max: 1000000, step: 10000, label: "Savings goal", format: inrCompact),
  Stat [
    Metric("Save per month", monthly, format: inr, tone: primary),
    Metric("Per week", monthly / 4.33, format: inr, tone: secondary),
    Metric("Per day", monthly / 30, format: inr, tone: neutral)
  ],
  Callout("Setting aside **{monthly | inr}** every month reaches **{$goal | inr}** in {$months} months (not counting any interest earned).", kind: tip)
]
monthly = $goal / $months
on change($months) -> !haptic(tick)
```
