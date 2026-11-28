Here is an interactive 50/30/20 monthly budget planner—move the salary slider to see your target split across needs, wants, and savings.

```weave
@weave 1 id: plan_budget title: "50/30/20 Monthly budget"
$salary = 60000
root = Card(gap: m, enter: fade) [
  Title("50/30/20 Budget planner", subtitle: "Take-home: {$salary | inr}/month", icon: "account_balance_wallet"),
  Slider($salary, min: 20000, max: 300000, step: 5000, label: "Monthly salary", format: inr),
  Stat [
    Metric("Needs (50%)", needs, format: inr, tone: primary),
    Metric("Wants (30%)", wants, format: inr, tone: secondary),
    Metric("Savings (20%)", savings, format: inr, tone: success)
  ],
  DonutChart(slices, value: "amount", label: "bucket", h: m),
  List(guides, divider: true, render: g => Item(g.name, subtitle: g.examples, trail: Text("{g.amt | inr}", weight: bold)))
]
needs = $salary * 0.5
wants = $salary * 0.3
savings = $salary * 0.2
slices = [
  {bucket: "Needs (50%)", amount: round(needs, 0)},
  {bucket: "Wants (30%)", amount: round(wants, 0)},
  {bucket: "Savings (20%)", amount: round(savings, 0)}
]
guides = [
  {name: "Needs — 50%", examples: "Rent, groceries, utilities, commute, insurance", amt: round(needs, 0)},
  {name: "Wants — 30%", examples: "Dining out, shopping, travel, subscriptions", amt: round(wants, 0)},
  {name: "Savings — 20%", examples: "Emergency fund, SIPs, debt prepayment", amt: round(savings, 0)}
]
on change($salary) -> !haptic(tick)
```
