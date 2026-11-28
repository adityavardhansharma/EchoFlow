Adjust the bill and party size to split the bill plus tip.
```weave
@weave 1 id: tip title: "Tip splitter"
$bill = 2400
$people = 4
root = Card(gap: m) [
  Stepper($bill, min: 0, max: 100000, step: 100, label: "Bill", format: inr),
  Stepper($people, min: 1, max: 30, step: 1, label: "People"),
  Metric("Tip (10%)", $bill * 0.10, format: inr),
  Metric("Total per person", $bill * 1.10 / $people, format: inr, size: l)
]
```
