Compare the daily cost of each plan.

```weave
@weave 1 id: mobile_compare title: "Mobile plan cost per day"
root = Column(gap: m) [
  Title("Mobile plan comparison"),
  Card(gap: s) [Title("Plan A"), Text("₹299 for 28 days"), Metric("Per day", 299 / 28, format: inr, tone: primary)],
  Card(gap: s) [Title("Plan B"), Text("₹719 for 84 days"), Metric("Per day", 719 / 84, format: inr, tone: primary)],
  Card(gap: s) [Title("Plan C"), Text("₹2,999 for 365 days"), Metric("Per day", 2999 / 365, format: inr, tone: primary)]
]
```
