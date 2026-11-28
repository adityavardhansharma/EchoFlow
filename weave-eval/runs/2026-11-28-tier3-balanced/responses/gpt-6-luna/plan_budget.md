Here’s a monthly 50/30/20 budget. Adjust the salary to update each allocation.

```weave
@weave 1 id: monthly_budget title: "Monthly budget"
$salary = 60000
root = Column(gap: m) [
  Title("50/30/20 plan", subtitle: "Monthly take-home salary"),
  Slider($salary, min: 20000, max: 200000, step: 5000, format: inr, label: "Salary"),
  Metric("Needs · 50%", $salary * 50%, format: inr, tone: primary),
  Metric("Wants · 30%", $salary * 30%, format: inr, tone: tertiary),
  Metric("Savings and debt · 20%", $salary * 20%, format: inr, tone: success),
  Text("Treat these as starting targets. Adjust for fixed costs and your priorities.")
]
```
