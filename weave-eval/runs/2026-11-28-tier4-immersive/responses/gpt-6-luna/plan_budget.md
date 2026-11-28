Here’s a monthly 50/30/20 starting point. Adjust the salary to see each allocation update.

```weave
@weave 1 id: monthly_budget title: "50 / 30 / 20 budget"
$salary = 60000
root = Column(gap: m) [
  Slider($salary, min: 20000, max: 300000, step: 5000, format: inr, label: "Monthly take-home salary"),
  Stat [Metric("Needs · 50%", $salary * 50%, format: inr, tone: primary), Metric("Wants · 30%", $salary * 30%, format: inr, tone: secondary), Metric("Savings · 20%", $salary * 20%, format: inr, tone: success)],
  Text("Needs: housing, food, utilities, transport and minimum debt payments. Wants: flexible spending. Savings: emergency fund, goals and extra debt repayment."),
  Callout("Treat this as a guide; adapt the percentages for your fixed costs and priorities.", kind: tip)
]
```
