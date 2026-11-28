Here is an interactive 50/30/20 monthly budget planner starting at a ₹60,000 salary.

```weave
@weave 1 id: plan_budget title: "50/30/20 Monthly Budget"
$salary = 60000
root = Card(gap: m) [
  Title("50/30/20 Budget Planner", subtitle: "Monthly allocation for {$salary | inr}", icon: "pie_chart"),
  Slider($salary, min: 15000, max: 300000, step: 5000, label: "Monthly salary", format: inr),
  Stat [
    Metric("Needs (50%)", needs, format: inr, tone: primary),
    Metric("Wants (30%)", wants, format: inr, tone: secondary),
    Metric("Savings (20%)", savings, format: inr, tone: success)
  ],
  DonutChart(buckets, value: "amount", label: "bucket", h: m),
  List(buckets, render: b => Item(b.bucket, subtitle: b.desc, trail: Text("{b.amount | inr}", style: titleSmall, tone: primary)))
]
needs = $salary * 0.50
wants = $salary * 0.30
savings = $salary * 0.20
buckets = [
  {bucket: "Needs (50%)", amount: needs, desc: "Rent, groceries, utilities, commute"},
  {bucket: "Wants (30%)", amount: wants, desc: "Dining out, shopping, entertainment"},
  {bucket: "Savings (20%)", amount: savings, desc: "Emergency fund, SIPs, investments"}
]
on change($salary) -> !haptic(tick)
```
