Change the bill and group size to see each person’s share.

```weave
@weave 1 id: tip_split title: "Tip splitter"
$bill = 2400
$people = 4
root = Card(gap: m) [
  Title("Tip splitter", subtitle: "Tip rate: 10%"),
  NumberField($bill, label: "Bill amount", prefix: "₹", min: 0),
  NumberField($people, label: "People", min: 1),
  Stat [
    Metric("Tip", $bill * 0.1, format: inr, tone: tertiary),
    Metric("Total bill", $bill * 1.1, format: inr, tone: neutral),
    Metric("Per person", $bill * 1.1 / max(1, $people), format: inr, tone: primary)
  ]
]
```
